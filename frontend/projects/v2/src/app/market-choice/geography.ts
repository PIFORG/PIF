import { ShapeUtils, Vector2 } from 'three';
import { onMap, toSphere, type Vec3 } from './globe-math';

/**
 * Countries of the world as raised, curved solids. Outlines: Natural Earth 1:110m (public domain), packaged as
 * TopoJSON by world-atlas 2.0.2 (countries-110m.json, ISC licence), kept in the project so nothing is loaded
 * from the internet.
 */
type LonLat = [number, number];
type Ring = LonLat[];
/** Outer ring, then holes. */
export type Polygon = Ring[];

export interface Country {
  name: string;
  polygons: Polygon[];
}

export interface Topology {
  transform: { scale: number[]; translate: number[] };
  arcs: number[][][];
  objects: { countries: { geometries: { type: string; arcs: unknown; properties: { name: string } }[] } };
}

/** Longest edge of a triangle, in degrees: short enough for a flat facet to follow the sphere. */
const MAX_EDGE = 4;

/** TopoJSON stores each shared border once, as differences between successive points. */
export function decodeCountries(topology: Topology): Country[] {
  const { scale, translate } = topology.transform;
  const arcs = topology.arcs.map((arc) => {
    let x = 0;
    let y = 0;
    return arc.map(([dx, dy]): LonLat => [(x += dx) * scale[0] + translate[0], (y += dy) * scale[1] + translate[1]]);
  });
  // A negative index means the border is walked backwards; the first point repeats the end of the previous one.
  const ring = (indexes: number[]): Ring =>
    indexes.flatMap((i, n) => {
      const arc = i < 0 ? [...arcs[~i]].reverse() : arcs[i];
      return n ? arc.slice(1) : arc;
    });
  return topology.objects.countries.geometries.map((g) => ({
    name: g.properties.name,
    polygons: (g.type === 'Polygon' ? [g.arcs as number[][]] : (g.arcs as number[][][])).map((p) => p.map(ring)),
  }));
}

/** Makes longitudes continuous across the 180° meridian, and closes a ring that goes round a pole through it. */
function unroll(ring: Ring, near?: number): Ring {
  const turn = (lon: number, ref: number) => lon + 360 * Math.round((ref - lon) / 360);
  const out: Ring = [];
  for (const [lon, lat] of ring) out.push([turn(lon, out.at(-1)?.[0] ?? near ?? lon), lat]);
  const [first, last] = [out[0], out[out.length - 1]];
  if (Math.abs(last[0] - first[0]) > 180) {
    const pole = first[1] < 0 ? -90 : 90;
    out.push([last[0], pole], [first[0], pole]);
  } else {
    out.pop(); // the closing point repeats the first
  }
  return out;
}

const flatLength = (a: LonLat, b: LonLat) => Math.hypot(a[0] - b[0], a[1] - b[1]);
const middle = (a: LonLat, b: LonLat): LonLat => [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2];

/** Halves the longest edge until every edge is short; neighbours cut a shared edge at the same point (no crack). */
function refine(a: LonLat, b: LonLat, c: LonLat, emit: (a: LonLat, b: LonLat, c: LonLat) => void): void {
  const ab = flatLength(a, b);
  const bc = flatLength(b, c);
  const ca = flatLength(c, a);
  const longest = Math.max(ab, bc, ca);
  if (longest <= MAX_EDGE) return emit(a, b, c);
  if (longest === bc) return refine(b, c, a, emit);
  if (longest === ca) return refine(c, a, b, emit);
  const m = middle(a, b);
  refine(a, m, c, emit);
  refine(m, b, c, emit);
}

function eachEdge(ring: Ring, emit: (a: LonLat, b: LonLat) => void): void {
  ring.forEach((a, i) => {
    const b = ring[(i + 1) % ring.length];
    const steps = Math.max(1, Math.ceil(flatLength(a, b) / MAX_EDGE));
    const at = (t: number): LonLat => [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t];
    for (let s = 0; s < steps; s++) emit(at(s / steps), at((s + 1) / steps));
  });
}

const isPole = (p: LonLat) => Math.abs(p[1]) === 90;

export interface Solid {
  positions: number[];
  normals: number[];
  /** Place of each point on a world map, to cover the solid with a picture of the Earth. */
  uvs: number[];
}

/** Curved top at radius `top`, and the side walls down to radius `base`. Triangles, three points each. */
export function solid(polygons: Polygon[], base: number, top: number): Solid {
  const positions: number[] = [];
  const normals: number[] = [];
  const uvs: number[] = [];
  for (const polygon of polygons) {
    const outer = unroll(polygon[0]);
    const holes = polygon.slice(1).map((h) => unroll(h, outer[0][0]));
    const flat = (ring: Ring) => ring.map(([x, y]) => new Vector2(x, y));
    const points = [outer, ...holes].flat();
    for (const [i, j, k] of ShapeUtils.triangulateShape(flat(outer), holes.map(flat))) {
      const [a, b, c] = [points[i], points[j], points[k]];
      // Counter-clockwise on the map is outward on the sphere.
      const area = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1]);
      refine(a, area < 0 ? c : b, area < 0 ? b : c, (...triangle) => {
        for (const [lon, lat] of triangle) {
          positions.push(...toSphere(lat, lon, top));
          normals.push(...toSphere(lat, lon));
          uvs.push(...onMap(lat, lon));
        }
      });
    }
    for (const ring of [outer, ...holes]) {
      eachEdge(ring, (a, b) => {
        if (isPole(a) || isPole(b)) return;
        const [a0, a1, b0, b1] = [
          toSphere(a[1], a[0], base),
          toSphere(a[1], a[0], top),
          toSphere(b[1], b[0], base),
          toSphere(b[1], b[0], top),
        ];
        const n = cross(sub(b0, a0), sub(a1, a0));
        const length = Math.hypot(...n) || 1;
        positions.push(...a0, ...b0, ...b1, ...a0, ...b1, ...a1);
        for (const [lon, lat] of [a, b, b, a, b, a]) uvs.push(...onMap(lat, lon));
        for (let i = 0; i < 6; i++) normals.push(n[0] / length, n[1] / length, n[2] / length);
      });
    }
  }
  return { positions, normals, uvs };
}

/** Outlines of the countries on the sphere, as pairs of points for line segments. */
export function borders(polygons: Polygon[], radius: number): number[] {
  const out: number[] = [];
  for (const ring of polygons.flat()) {
    eachEdge(unroll(ring), (a, b) => {
      if (!isPole(a) && !isPole(b)) out.push(...toSphere(a[1], a[0], radius), ...toSphere(b[1], b[0], radius));
    });
  }
  return out;
}

const sub = (a: Vec3, b: Vec3): Vec3 => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
const cross = (a: Vec3, b: Vec3): Vec3 => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
