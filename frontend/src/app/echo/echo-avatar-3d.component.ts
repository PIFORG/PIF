import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  inject,
  input,
  viewChild,
} from '@angular/core';
import * as THREE from 'three';
import { RoomEnvironment } from 'three/examples/jsm/environments/RoomEnvironment.js';

/**
 * Finboursa's 3D avatar — a procedural WebGL robot (Three.js). Original character (not a
 * copy of any brand mascot). Idle float + gentle rotation; a livelier "talking" state
 * (set `speaking`) pulses the mouth/glow in time with Finboursa's French speech. Honours
 * prefers-reduced-motion, resizes with its host, and disposes all GPU resources on destroy.
 */
@Component({
  selector: 'mtr-echo-avatar-3d',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<canvas #canvas class="ea3d-canvas" aria-hidden="true"></canvas>`,
  styles: [
    `
      :host {
        display: block;
        width: 100%;
        height: 100%;
        line-height: 0;
      }
      .ea3d-canvas {
        display: block;
        width: 100%;
        height: 100%;
      }
    `,
  ],
})
export class EchoAvatar3dComponent {
  /** Lively "talking" animation while Finboursa speaks. */
  readonly speaking = input(false);
  /** Subtle "listening" highlight (push-to-talk). */
  readonly listening = input(false);
  /** "Thinking" state while Finboursa prepares an answer (eyes glance up, calmer idle). */
  readonly thinking = input(false);

  private readonly canvasRef = viewChild.required<ElementRef<HTMLCanvasElement>>('canvas');
  private readonly destroyRef = inject(DestroyRef);

  private renderer?: THREE.WebGLRenderer;
  private scene?: THREE.Scene;
  private camera?: THREE.PerspectiveCamera;
  private root?: THREE.Group;
  private head?: THREE.Group;
  private body?: THREE.Mesh;
  private mouth?: THREE.Mesh;
  private ring?: THREE.Mesh;
  private ringMat?: THREE.MeshStandardMaterial;
  private cyanMat?: THREE.MeshStandardMaterial;
  private readonly eyes: THREE.Mesh[] = [];
  private readonly eyeBase: THREE.Vector3[] = [];
  private rimLight?: THREE.PointLight;
  private raf = 0;
  private clock = new THREE.Clock();
  private nextBlink = 1.2;
  private blinkT = -1;
  private lastT = 0;
  // Fouchika-style animation state: smoothed cursor look + speech level.
  private readonly pointer = new THREE.Vector2();
  private readonly look = new THREE.Vector2();
  private level = 0;
  private stateSince = 0;
  private lastState: 'idle' | 'listening' | 'thinking' | 'speaking' = 'idle';
  private resizeObs?: ResizeObserver;
  private readonly disposables: (THREE.BufferGeometry | THREE.Material | THREE.Texture)[] = [];

  constructor() {
    afterNextRender(() => this.init());
    this.destroyRef.onDestroy(() => this.teardown());
  }

  private reducedMotion(): boolean {
    return typeof window !== 'undefined' && !!window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  }

  /** Cursor position relative to the avatar, in [-1, 1] — drives the head/eye follow. */
  private readonly onPointer = (e: PointerEvent): void => {
    const canvas = this.canvasRef().nativeElement;
    const r = canvas.getBoundingClientRect();
    if (!r.width) return;
    const cx = r.left + r.width / 2;
    const cy = r.top + r.height / 2;
    this.pointer.set(
      THREE.MathUtils.clamp((e.clientX - cx) / (window.innerWidth * 0.5), -1, 1),
      THREE.MathUtils.clamp((e.clientY - cy) / (window.innerHeight * 0.5), -1, 1),
    );
  };

  private mat(opts: THREE.MeshStandardMaterialParameters): THREE.MeshStandardMaterial {
    const m = new THREE.MeshStandardMaterial(opts);
    this.disposables.push(m);
    return m;
  }

  private geo<T extends THREE.BufferGeometry>(g: T): T {
    this.disposables.push(g);
    return g;
  }

  private init(): void {
    const canvas = this.canvasRef().nativeElement;
    const host = canvas.parentElement ?? canvas;
    const w = Math.max(1, host.clientWidth || 160);
    const h = Math.max(1, host.clientHeight || 160);

    const renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: 'low-power' });
    renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
    renderer.setSize(w, h, false);
    renderer.setClearColor(0x000000, 0); // transparent background (frameless floating avatar)
    renderer.toneMapping = THREE.ACESFilmicToneMapping;
    renderer.toneMappingExposure = 1.02;
    this.renderer = renderer;

    const scene = new THREE.Scene();
    this.scene = scene;

    // Soft studio reflections for the glossy white shell.
    const pmrem = new THREE.PMREMGenerator(renderer);
    const envTex = pmrem.fromScene(new RoomEnvironment(), 0.04).texture;
    scene.environment = envTex;
    this.disposables.push(envTex);
    pmrem.dispose();

    const camera = new THREE.PerspectiveCamera(32, w / h, 0.1, 50);
    camera.position.set(0, 0.18, 5.1);
    camera.lookAt(0, 0.18, 0);
    this.camera = camera;

    // Lighting — cool rim + warm fill for the neon-product look.
    const key = new THREE.DirectionalLight(0xffffff, 1.5);
    key.position.set(2.2, 3, 3.5);
    scene.add(key);
    const fill = new THREE.DirectionalLight(0xbfe9ff, 0.5);
    fill.position.set(-3, -1, 2);
    scene.add(fill);
    const rim = new THREE.PointLight(0x59e8ff, 5, 18, 2);
    rim.position.set(-2.4, 1.6, -2);
    scene.add(rim);
    this.rimLight = rim;
    scene.add(new THREE.AmbientLight(0x1b2440, 0.5));

    this.root = this.buildRobot();
    scene.add(this.root);

    this.resizeObs = new ResizeObserver(() => this.onResize());
    this.resizeObs.observe(host);
    window.addEventListener('pointermove', this.onPointer, { passive: true });

    this.clock.start();
    this.loop();
  }

  private buildRobot(): THREE.Group {
    const root = new THREE.Group();
    const head = new THREE.Group();
    this.head = head;
    root.add(head);

    const white = this.mat({ color: 0xd7dfea, metalness: 0.25, roughness: 0.5, envMapIntensity: 0.6 });
    const navy = this.mat({ color: 0x1c2a63, metalness: 0.45, roughness: 0.35 });
    const visorMat = this.mat({ color: 0x05070e, metalness: 0.2, roughness: 0.06 });
    // Emissive intensities run high since there is no bloom post-pass (kept for a transparent background).
    const cyan = this.mat({ color: 0x031016, emissive: 0x59e8ff, emissiveIntensity: 3.4, roughness: 0.5 });
    const blue = this.mat({ color: 0x030a1a, emissive: 0x2f7bff, emissiveIntensity: 2.9, roughness: 0.5 });
    const amber = this.mat({ color: 0x1a1203, emissive: 0xffb02e, emissiveIntensity: 3.0, roughness: 0.5 });
    this.cyanMat = cyan;

    // Head shell — a slightly squashed sphere.
    const shell = new THREE.Mesh(this.geo(new THREE.SphereGeometry(1, 64, 48)), white);
    shell.scale.set(1.08, 1, 0.98);
    head.add(shell);

    // Dark glossy visor on the front.
    const visor = new THREE.Mesh(this.geo(new THREE.SphereGeometry(0.82, 64, 48)), visorMat);
    visor.scale.set(1.02, 0.86, 0.6);
    visor.position.set(0, 0.02, 0.5);
    head.add(visor);

    // Blue neon ring around the visor (pulses while listening).
    const ring = new THREE.Mesh(this.geo(new THREE.TorusGeometry(0.82, 0.045, 24, 80)), blue);
    ring.scale.set(1.02, 0.9, 1);
    ring.position.set(0, 0.02, 0.56);
    head.add(ring);
    this.ring = ring;
    this.ringMat = blue;

    // Eyes — happy curved arcs (cyan) that glance toward the cursor.
    const eyeGeo = this.geo(new THREE.TorusGeometry(0.16, 0.035, 16, 40, Math.PI));
    const eyeL = new THREE.Mesh(eyeGeo, cyan);
    eyeL.position.set(-0.3, 0.12, 0.92);
    eyeL.rotation.z = Math.PI;
    head.add(eyeL);
    const eyeR = new THREE.Mesh(eyeGeo, cyan);
    eyeR.position.set(0.3, 0.12, 0.92);
    eyeR.rotation.z = Math.PI;
    head.add(eyeR);
    this.eyes.push(eyeL, eyeR);
    this.eyeBase.push(eyeL.position.clone(), eyeR.position.clone());

    // Mouth — a smiling arc that animates while talking.
    const mouth = new THREE.Mesh(
      this.geo(new THREE.TorusGeometry(0.22, 0.04, 16, 48, Math.PI * 0.8)),
      cyan,
    );
    mouth.position.set(0, -0.16, 0.92);
    mouth.rotation.z = Math.PI + Math.PI * 0.1;
    head.add(mouth);
    this.mouth = mouth;

    // Side ear discs with amber rings.
    for (const sx of [-1, 1]) {
      const ear = new THREE.Mesh(this.geo(new THREE.CylinderGeometry(0.26, 0.26, 0.12, 36)), navy);
      ear.rotation.z = Math.PI / 2;
      ear.position.set(sx * 1.06, 0.02, 0);
      head.add(ear);
      const earRing = new THREE.Mesh(this.geo(new THREE.TorusGeometry(0.17, 0.028, 16, 40)), amber);
      earRing.rotation.y = Math.PI / 2;
      earRing.position.set(sx * 1.14, 0.02, 0);
      head.add(earRing);
    }

    // Antenna with a glowing amber tip.
    const stalk = new THREE.Mesh(this.geo(new THREE.CylinderGeometry(0.02, 0.02, 0.34, 12)), white);
    stalk.position.set(-0.5, 1.02, 0);
    stalk.rotation.z = 0.25;
    head.add(stalk);
    const tip = new THREE.Mesh(this.geo(new THREE.SphereGeometry(0.07, 20, 16)), amber);
    tip.position.set(-0.58, 1.2, 0);
    head.add(tip);

    // A small rounded body/collar below the head so it reads as a character, not just a ball.
    const body = new THREE.Mesh(this.geo(new THREE.SphereGeometry(0.62, 48, 36)), white);
    body.scale.set(1.15, 0.7, 0.95);
    body.position.set(0, -1.18, 0.05);
    root.add(body);
    this.body = body;
    const collar = new THREE.Mesh(this.geo(new THREE.TorusGeometry(0.42, 0.05, 20, 60)), cyan);
    collar.rotation.x = Math.PI / 2.3;
    collar.scale.set(1.1, 1, 0.8);
    collar.position.set(0, -0.86, 0.2);
    root.add(collar);

    root.position.y = 0.3;
    root.scale.setScalar(0.82);
    return root;
  }

  private loop = (): void => {
    this.raf = requestAnimationFrame(this.loop);
    const t = this.clock.getElapsedTime();
    const dt = Math.min(Math.max(t - this.lastT, 0.0001), 0.05);
    this.lastT = t;
    const calm = this.reducedMotion();
    const k = 1 - Math.exp(-dt * 10); // ≈0.3 s crossfade between poses

    // ── State machine (idle → listening → thinking → speaking) ───────────
    const state: typeof this.lastState = this.speaking()
      ? 'speaking'
      : this.thinking()
        ? 'thinking'
        : this.listening()
          ? 'listening'
          : 'idle';
    if (state !== this.lastState) {
      this.lastState = state;
      this.stateSince = t;
    }

    // ── Speech "energy" envelope → smoothed level (no audio bus, so synth) ─
    let energy = 0;
    if (!calm && state === 'speaking') {
      energy = Math.max(0, Math.sin(t * 10) * 0.42 + Math.sin(t * 4.3) * 0.3 + Math.sin(t * 17.1) * 0.14 + 0.2);
    } else if (!calm && state === 'listening') {
      energy = Math.max(0, Math.sin(t * 9) * 0.32 + Math.sin(t * 3.7) * 0.22 + 0.16);
    }
    this.level += (energy - this.level) * Math.min(1, dt * (energy > this.level ? 22 : 10));

    // ── Cursor follow (smoothed) ─────────────────────────────────────────
    this.look.lerp(calm ? this.look.set(0, 0) : this.pointer, 1 - Math.exp(-dt * 4));

    // ── Head: idle drift + cursor follow + state cues ────────────────────
    if (this.root && this.head) {
      const breath = calm ? 0 : Math.sin(t * 2.1);
      const floatAmp = calm ? 0 : state === 'speaking' ? 0.07 : 0.045;
      const follow = state === 'thinking' ? 0.2 : state === 'idle' ? 1 : 0.6;
      let hy = (calm ? 0 : Math.sin(t * 0.5) * 0.14) + this.look.x * 0.5 * follow;
      let hx = (calm ? 0 : Math.sin(t * 0.37) * 0.04) + this.look.y * 0.2 * follow;
      let hz = calm ? 0 : Math.sin(t * 0.6) * 0.02;
      if (state === 'speaking') hx += this.level * 0.06 + Math.sin(t * 4.2) * 0.015;
      if (state === 'listening') hz += Math.sin(t * 1.5) * 0.05; // curious tilt
      if (state === 'thinking') {
        hx -= 0.1; // chin up, gazing away
        hy += 0.18;
      }
      this.root.position.y = 0.3 + Math.sin(t * (state === 'speaking' ? 2.4 : 1.4)) * floatAmp + breath * 0.012;
      this.head.rotation.y += (hy - this.head.rotation.y) * k;
      this.head.rotation.x += (hx - this.head.rotation.x) * k;
      this.head.rotation.z += (hz - this.head.rotation.z) * k;
    }

    // ── Breathing: subtle body swell ─────────────────────────────────────
    if (this.body && !calm) {
      const breath = Math.sin(t * 2.1);
      this.body.scale.set(1.15 + breath * 0.012, 0.7 + breath * 0.01, 0.95 + breath * 0.012);
    }

    // ── Eyes glance toward the cursor; look up while thinking ────────────
    const ex = state === 'thinking' ? 0.02 : this.look.x * 0.06;
    const ey = state === 'thinking' ? 0.05 : -this.look.y * 0.035;
    for (let i = 0; i < this.eyes.length; i++) {
      const b = this.eyeBase[i];
      this.eyes[i].position.x += (b.x + ex - this.eyes[i].position.x) * k;
      this.eyes[i].position.y += (b.y + ey - this.eyes[i].position.y) * k;
    }

    // ── Mouth lip-sync from the speech level ─────────────────────────────
    if (this.mouth) {
      const open = state === 'speaking' ? 0.8 + this.level * 1.5 : state === 'listening' ? 1.05 : 1;
      const cur = this.mouth.scale.y + (open - this.mouth.scale.y) * Math.min(1, dt * 25);
      this.mouth.scale.set(1, Math.max(0.6, cur), 1);
    }

    // ── Blink (randomised) — quick head squash reads as a blink ──────────
    if (!calm) {
      if (this.blinkT < 0 && t >= this.nextBlink) {
        this.blinkT = t;
        this.nextBlink = t + 1.8 + Math.random() * 3.5;
      }
      if (this.blinkT >= 0 && this.head) {
        const b = (t - this.blinkT) / 0.14;
        this.head.scale.y = b < 1 ? 1 - Math.sin(b * Math.PI) * 0.08 : 1;
        if (b >= 1) this.blinkT = -1;
      }
    }

    // ── Listening ring pulses with the "mic" level ───────────────────────
    if (this.ring && this.ringMat) {
      const ringOn = state === 'listening' ? 1 : 0;
      const s = 1 + ringOn * (this.level * 0.3 + Math.sin(t * 3) * 0.03);
      this.ring.scale.set(1.02 * s, 0.9 * s, 1);
      const target = 2.9 + ringOn * this.level * 2.6;
      this.ringMat.emissiveIntensity += (target - this.ringMat.emissiveIntensity) * k;
    }

    // ── Neon face glow lifts while speaking (replaces the old bloom pulse) ─
    if (this.cyanMat) {
      const target = 3.4 + (state === 'speaking' ? this.level * 1.8 : state === 'thinking' ? 0.3 : 0);
      this.cyanMat.emissiveIntensity += (target - this.cyanMat.emissiveIntensity) * k;
    }
    if (this.rimLight) {
      const target = state === 'listening' ? 9 : state === 'speaking' ? 7.5 : state === 'thinking' ? 6.5 : 6;
      this.rimLight.intensity += (target - this.rimLight.intensity) * k;
    }

    // Skip GPU work while hidden (e.g. launcher button while the panel is open).
    const canvas = this.canvasRef().nativeElement;
    if (!canvas.clientWidth || !canvas.clientHeight) return;
    if (this.scene && this.camera) this.renderer?.render(this.scene, this.camera);
  };

  private onResize(): void {
    const canvas = this.canvasRef().nativeElement;
    const host = canvas.parentElement ?? canvas;
    const w = Math.max(1, host.clientWidth);
    const h = Math.max(1, host.clientHeight);
    if (!this.renderer || !this.camera) return;
    this.renderer.setSize(w, h, false);
    this.camera.aspect = w / h;
    this.camera.updateProjectionMatrix();
  }

  private teardown(): void {
    cancelAnimationFrame(this.raf);
    this.resizeObs?.disconnect();
    window.removeEventListener('pointermove', this.onPointer);
    for (const d of this.disposables) d.dispose();
    this.renderer?.dispose();
    this.scene?.clear();
    this.renderer = undefined;
    this.scene = undefined;
  }
}
