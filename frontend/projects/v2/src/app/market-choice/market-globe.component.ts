import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  inject,
  input,
  output,
  viewChild,
  signal,
  viewChildren,
} from '@angular/core';
import {
  AdditiveBlending,
  BackSide,
  BufferGeometry,
  Color,
  DirectionalLight,
  Float32BufferAttribute,
  DoubleSide,
  FrontSide,
  Group,
  HemisphereLight,
  LineBasicMaterial,
  LineSegments,
  Mesh,
  MeshBasicMaterial,
  MeshStandardMaterial,
  PerspectiveCamera,
  Raycaster,
  RepeatWrapping,
  RingGeometry,
  Scene,
  ShaderMaterial,
  SphereGeometry,
  SRGBColorSpace,
  type Texture,
  TextureLoader,
  Vector2,
  Vector3,
  WebGLRenderer,
} from 'three';
import { reducedMotion } from '../finboursa/answer-text';
import world from './countries-110m.json';
import { borders, decodeCountries, solid, type Polygon, type Topology } from './geography';
import { facing, graticule, nearestTurn, toSphere } from './globe-math';
import type { MarketId, Place } from './places';

const CAMERA_DISTANCE = 4.2;
/** Satellite picture of the Earth (NASA Blue Marble, see public/earth/CREDITS.txt), kept in the project. */
const PICTURE = 'earth/land_ocean_ice_2048.jpg';
/** Radius of the raised land; the sea is at 1. The relief is exaggerated so that it can be seen. */
const LAND = 1.016;
/** A press that moves less than this (pixels) is a click, not a drag. */
const CLICK_SLACK = 5;
/** Seconds to turn towards the chosen country. */
const FLIGHT = 1.1;
/** Idle spin (radians per second): slow while a market is in view, faster over the empty side. */
const SPIN_SLOW = 0.1;
const SPIN_FAST = 0.7;

/**
 * 3D globe with the countries as raised, curved solids; the market countries stand out and can be clicked. It
 * turns on its own, can be dragged, and flies to the chosen country before telling the page. Labels are real
 * buttons, so the choice also works with the keyboard; with prefers-reduced-motion the globe stays still and the
 * choice is immediate. Everything is drawn by code (Three.js) from the outlines of geography.ts.
 */
@Component({
  selector: 'mtr-market-globe',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <canvas
      #canvas
      aria-hidden="true"
      (pointerdown)="grab($event)"
      (pointermove)="drag($event)"
      (pointerup)="release($event)"
      (pointercancel)="cancel()"
      (pointerleave)="hovered.set(null)"
      [class.over]="hovered()"
    ></canvas>
    @for (p of places(); track p.id) {
      <button
        #label
        type="button"
        class="pin"
        [attr.data-id]="p.id"
        [class.lit]="hovered() === p.id"
        [disabled]="busy()"
        (click)="picked.emit(p.id)"
        (pointerenter)="hovered.set(p.id)"
        (pointerleave)="hovered.set(null)"
      >
        {{ p.country }}
      </button>
    }
  `,
  styleUrl: './market-globe.component.css',
})
export class MarketGlobeComponent {
  readonly places = input.required<Place[]>();
  readonly busy = input(false);
  readonly picked = output<MarketId>();

  /** The market country under the pointer. */
  protected readonly hovered = signal<MarketId | null>(null);

  private readonly canvasRef = viewChild.required<ElementRef<HTMLCanvasElement>>('canvas');
  private readonly labels = viewChildren<ElementRef<HTMLButtonElement>>('label');
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly still = reducedMotion();

  private renderer?: WebGLRenderer;
  private readonly scene = new Scene();
  private readonly camera = new PerspectiveCamera(32, 1, 0.1, 20);
  private readonly globe = new Group();
  private readonly pins = new Map<MarketId, { at: Vector3; pulse: Mesh<RingGeometry, MeshBasicMaterial> }>();
  private readonly owned: { dispose(): void }[] = [];
  /** Materials covered by the satellite picture; they keep their plain colors if it cannot be read. */
  private readonly covered: MeshStandardMaterial[] = [];
  private resize?: ResizeObserver;
  private frame = 0;
  private stopped = false;
  private last = 0;
  private size = { width: 1, height: 1 };

  private yaw = facing(0, -30).yaw;
  private pitch = facing(32, 0).pitch;
  private pointer: { x: number; y: number; moved: number } | null = null;
  private readonly lands = new Map<MarketId, Mesh<BufferGeometry, MeshStandardMaterial>>();
  private readonly sea = new Mesh<SphereGeometry, MeshStandardMaterial>();
  private readonly ray = new Raycaster();
  private flight: { from: number[]; to: number[]; t: number; done: () => void } | null = null;

  constructor() {
    afterNextRender(() => this.start());
    inject(DestroyRef).onDestroy(() => this.stop());
  }

  /** Turns the globe to a country; resolves once it faces the viewer. */
  flyTo(id: MarketId): Promise<void> {
    const place = this.places().find((p) => p.id === id);
    if (!place || !this.renderer) return Promise.resolve();
    const target = facing(place.lat, place.lon);
    const to = [nearestTurn(this.yaw, target.yaw), target.pitch];
    if (this.still) {
      [this.yaw, this.pitch] = to;
      return Promise.resolve();
    }
    return new Promise((done) => (this.flight = { from: [this.yaw, this.pitch], to, t: 0, done }));
  }

  private own<T extends { dispose(): void }>(resource: T): T {
    this.owned.push(resource);
    return resource;
  }

  private start(): void {
    try {
      this.renderer = new WebGLRenderer({ canvas: this.canvasRef().nativeElement, antialias: true, alpha: true });
    } catch {
      return; // no WebGL: the labels stay hidden and the country cards of the page do the same job
    }
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
    this.camera.position.z = CAMERA_DISTANCE;
    this.build();
    this.resize = new ResizeObserver(() => this.fit());
    this.resize.observe(this.host.nativeElement);
    this.fit();
    this.frame = requestAnimationFrame(this.tick);
  }

  private build(): void {
    const sun = new DirectionalLight(0xfff4e2, 3.4);
    sun.position.set(-3.2, 2.6, 3.4);
    const back = new DirectionalLight(0x2d7bff, 1.6);
    back.position.set(4, -1.5, -1);
    this.scene.add(sun, back, new HemisphereLight(0x9cc4ff, 0x0a1430, 0.7), this.globe);

    this.sea.geometry = this.own(new SphereGeometry(1, 96, 64));
    this.sea.material = this.own(new MeshStandardMaterial({ color: 0x0b2a5c, roughness: 0.95, metalness: 0 }));
    // Three.js starts its sphere at 90° W, a map at 180° W.
    this.sea.rotation.y = -Math.PI / 2;
    this.covered.push(this.sea.material);
    this.globe.add(this.sea);

    this.line(graticule(15, 1.001), 0x7fb2ff, 0.06);

    const countries = decodeCountries(world as unknown as Topology);
    const markets = new Map(this.places().map((p) => [p.atlasName, p.id]));
    this.land(
      countries.filter((c) => !markets.has(c.name)).flatMap((c) => c.polygons),
      0x6f8fb8,
    );
    for (const c of countries) {
      const id = markets.get(c.name);
      if (id) this.lands.set(id, this.land(c.polygons, 0x0fb894));
    }
    const others = countries.filter((c) => !markets.has(c.name)).flatMap((c) => c.polygons);
    const chosen = countries.filter((c) => markets.has(c.name)).flatMap((c) => c.polygons);
    this.line(borders(others, LAND + 0.0006), 0x0a1a38, 0.5);
    this.line(borders(chosen, LAND + 0.001), 0x0fedbe, 1);
    new TextureLoader().load(PICTURE, (picture) => this.cover(picture));

    // Air: a thin veil over the edge of the disc, and a glow around it.
    this.scene.add(this.air(1.024, FrontSide, 'pow(1.0 - max(0.0, n.z), 3.2) * 0.75'));
    this.scene.add(this.air(1.13, BackSide, 'pow(clamp(-n.z / 0.47, 0.0, 1.0), 3.0) * 0.7'));

    const dot = this.own(new SphereGeometry(0.012, 16, 12));
    const dotColor = this.own(new MeshBasicMaterial({ color: 0xffffff }));
    const ring = this.own(new RingGeometry(0.022, 0.028, 40));
    for (const place of this.places()) {
      const at = new Vector3(...toSphere(place.lat, place.lon, LAND + 0.004));
      const marker = new Mesh(dot, dotColor);
      marker.position.copy(at);
      const pulse = new Mesh(ring, this.own(new MeshBasicMaterial({ color: 0xffffff, transparent: true, side: DoubleSide })));
      pulse.position.copy(at);
      pulse.lookAt(at.clone().multiplyScalar(2));
      this.globe.add(marker, pulse);
      this.pins.set(place.id, { at, pulse });
    }
  }

  private land(polygons: Polygon[], color: number): Mesh<BufferGeometry, MeshStandardMaterial> {
    const { positions, normals, uvs } = solid(polygons, 0.998, LAND);
    const geometry = this.own(new BufferGeometry());
    geometry.setAttribute('position', new Float32BufferAttribute(positions, 3));
    geometry.setAttribute('normal', new Float32BufferAttribute(normals, 3));
    geometry.setAttribute('uv', new Float32BufferAttribute(uvs, 2));
    const mesh = new Mesh(geometry, this.own(new MeshStandardMaterial({ color, roughness: 0.85, side: DoubleSide })));
    this.covered.push(mesh.material);
    this.globe.add(mesh);
    return mesh;
  }

  /** Lays the satellite picture over the sea and the raised countries. */
  private cover(picture: Texture): void {
    if (this.stopped) return picture.dispose();
    this.own(picture);
    picture.colorSpace = SRGBColorSpace;
    picture.wrapS = RepeatWrapping; // the countries across the 180° meridian go past the edge of the map
    picture.anisotropy = this.renderer?.capabilities.getMaxAnisotropy() ?? 1;
    for (const material of this.covered) {
      material.map = picture;
      material.color.setHex(0xffffff);
      material.needsUpdate = true;
    }
  }

  private line(points: number[], color: number, opacity: number): void {
    const geometry = this.own(new BufferGeometry());
    geometry.setAttribute('position', new Float32BufferAttribute(points, 3));
    this.globe.add(new LineSegments(geometry, this.own(new LineBasicMaterial({ color, transparent: true, opacity }))));
  }

  /** Light scattered by the air on a shell; `strength` is a GLSL expression of the normal n seen by the camera. */
  private air(radius: number, side: typeof FrontSide | typeof BackSide, strength: string): Mesh {
    const material = new ShaderMaterial({
      side,
      blending: AdditiveBlending,
      transparent: true,
      depthWrite: false,
      uniforms: { tint: { value: new Color(0x4f9dff) } },
      vertexShader:
        'varying vec3 n; void main(){ n = normalize(normalMatrix * normal); gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }',
      fragmentShader: `uniform vec3 tint; varying vec3 n; void main(){ gl_FragColor = vec4(tint, ${strength}); }`,
    });
    return new Mesh(this.own(new SphereGeometry(radius, 96, 64)), this.own(material));
  }

  private fit(): void {
    const { clientWidth: width, clientHeight: height } = this.host.nativeElement;
    if (!width || !height || !this.renderer) return;
    this.size = { width, height };
    this.renderer.setSize(width, height, false);
    this.camera.aspect = width / height;
    // Keep the whole sphere in view when the area is taller than wide.
    this.camera.position.z = CAMERA_DISTANCE / Math.min(1, this.camera.aspect);
    this.camera.updateProjectionMatrix();
  }

  private readonly tick = (now: number): void => {
    this.frame = requestAnimationFrame(this.tick);
    const dt = (now - (this.last || now)) / 1000;
    this.last = now;
    this.move(dt);
    this.globe.rotation.set(this.pitch, this.yaw, 0);
    this.globe.updateMatrixWorld();
    this.placeLabels(now / 1000);
    for (const [id, mesh] of this.lands) mesh.material.emissive.setHex(this.hovered() === id ? 0x0a7f68 : 0x075243);
    this.renderer?.render(this.scene, this.camera);
  };

  private move(dt: number): void {
    const f = this.flight;
    if (f) {
      f.t = Math.min(1, f.t + dt / FLIGHT);
      const e = f.t * f.t * (3 - 2 * f.t);
      this.yaw = f.from[0] + (f.to[0] - f.from[0]) * e;
      this.pitch = f.from[1] + (f.to[1] - f.from[1]) * e;
      if (f.t === 1) {
        this.flight = null;
        f.done();
      }
      return;
    }
    if (this.pointer || this.hovered() || this.still || this.busy() || this.host.nativeElement.matches(':has(.pin:focus-visible)')) return;
    const inView = [...this.pins.values()].some(({ at }) => at.clone().applyEuler(this.globe.rotation).z > 0.35);
    // A long pause (hidden tab) must not make the globe jump.
    this.yaw += Math.min(0.05, dt) * (inView ? SPIN_SLOW : SPIN_FAST);
  }

  private placeLabels(time: number): void {
    for (const { nativeElement: el } of this.labels()) {
      const pin = this.pins.get(el.dataset['id'] as MarketId);
      if (!pin) continue;
      const beat = this.still ? 0 : (time * 0.6) % 1;
      pin.pulse.scale.setScalar(1 + beat * 1.8);
      pin.pulse.material.opacity = 1 - beat;
      const p = pin.at.clone().applyMatrix4(this.globe.matrixWorld);
      // A point of the sphere is visible when it is nearer than the horizon seen from the camera.
      const visible = p.z > 1 / this.camera.position.z + 0.06;
      p.project(this.camera);
      const x = ((p.x + 1) / 2) * this.size.width;
      const y = ((1 - p.y) / 2) * this.size.height;
      // Near the right edge the label goes to the left of its point; on a phone New York always does, clear of the two others.
      const crowded = el.dataset['id'] === 'US' && this.size.width < 420 && x > el.offsetWidth + 14;
      const left = crowded || x + 14 + el.offsetWidth > this.size.width ? `calc(${x.toFixed(1)}px - 100% - 28px)` : `${x.toFixed(1)}px`;
      el.style.transform = `translate(${left}, ${y.toFixed(1)}px)`;
      el.style.visibility = visible ? 'visible' : 'hidden';
    }
  }

  protected grab(event: PointerEvent): void {
    if (this.flight || this.busy()) return;
    (event.target as HTMLElement).setPointerCapture(event.pointerId);
    this.pointer = { x: event.clientX, y: event.clientY, moved: 0 };
  }

  protected drag(event: PointerEvent): void {
    const from = this.pointer;
    if (!from) {
      this.hovered.set(this.flight || this.busy() ? null : this.countryAt(event));
      return;
    }
    const [dx, dy] = [event.clientX - from.x, event.clientY - from.y];
    const perPixel = 2 / Math.min(this.size.width, this.size.height);
    this.yaw += dx * perPixel;
    this.pitch = Math.max(-1.2, Math.min(1.2, this.pitch + dy * perPixel));
    this.pointer = { x: event.clientX, y: event.clientY, moved: from.moved + Math.hypot(dx, dy) };
  }

  protected release(event: PointerEvent): void {
    const clicked = this.pointer && this.pointer.moved < CLICK_SLACK;
    this.pointer = null;
    const id = clicked ? this.countryAt(event) : null;
    if (id) this.picked.emit(id);
  }

  protected cancel(): void {
    this.pointer = null;
  }

  /** The market country under the pointer; the sea sphere hides those on the far side. */
  private countryAt(event: PointerEvent): MarketId | null {
    const box = this.canvasRef().nativeElement.getBoundingClientRect();
    const at = new Vector2(((event.clientX - box.left) / box.width) * 2 - 1, 1 - ((event.clientY - box.top) / box.height) * 2);
    this.ray.setFromCamera(at, this.camera);
    const hit = this.ray.intersectObjects([this.sea, ...this.lands.values()], false)[0]?.object;
    return [...this.lands].find(([, mesh]) => mesh === hit)?.[0] ?? null;
  }

  private stop(): void {
    this.stopped = true;
    cancelAnimationFrame(this.frame);
    this.resize?.disconnect();
    this.flight?.done();
    for (const resource of this.owned) resource.dispose();
    this.renderer?.dispose();
  }
}
