import world from './countries-110m.json';
import { borders, decodeCountries, solid, type Polygon, type Topology } from './geography';
import { onMap, toSphere } from './globe-math';
import { PLACES } from './places';

const EARTH_RADIUS_KM = 6371;
const countries = decodeCountries(world as unknown as Topology);
const country = (name: string) => countries.find((c) => c.name === name)!;

/** Area of the curved top (the triangles whose three points lie on the unit sphere), in km². */
function topArea(polygons: Polygon[]): number {
  const p = solid(polygons, 0.9, 1).positions;
  let area = 0;
  for (let i = 0; i < p.length; i += 9) {
    const [a, b, c] = [p.slice(i, i + 3), p.slice(i + 3, i + 6), p.slice(i + 6, i + 9)];
    if ([a, b, c].some((v) => Math.hypot(...v) < 0.999)) continue;
    const u = a.map((v, k) => b[k] - v);
    const w = a.map((v, k) => c[k] - v);
    area += Math.hypot(u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]) / 2;
  }
  return area * EARTH_RADIUS_KM ** 2;
}

describe('countries of the globe', () => {
  it('has an outline for each market', () => {
    for (const place of PLACES) expect(country(place.atlasName), place.country).toBeDefined();
  });

  // Published land areas (km²); the 1:110m outlines are simplified, hence the 5 % tolerance.
  it.each([
    ['Tunisia', 163_610],
    ['France', 643_801 - 5_642], // with French Guiana; Guadeloupe, Martinique, Réunion and Mayotte are not in the 1:110m map
    ['United States of America', 9_525_067],
    ['Russia', 17_098_246], // crosses the 180° meridian
    ['South Africa', 1_221_037], // has a hole: Lesotho
    ['Antarctica', 12_300_000], // goes round the pole; grounded ice only, the map leaves out the floating ice shelves
  ])('gives %s its real area', (name, km2) => {
    expect(Math.abs(topArea(country(name).polygons) / km2 - 1)).toBeLessThan(0.05);
  });

  it('covers 29 % of the Earth with land', () => {
    const share = topArea(countries.flatMap((c) => c.polygons)) / (4 * Math.PI * EARTH_RADIUS_KM ** 2);
    expect(share).toBeGreaterThan(0.28);
    expect(share).toBeLessThan(0.3);
  });

  it('lays the picture of the Earth at the right place', () => {
    expect(onMap(0, 0)).toEqual([0.5, 0.5]);
    expect(onMap(90, -180)).toEqual([0, 1]);
    const { positions: p, uvs } = solid(country('Tunisia').polygons, 0.9, 1);
    expect(uvs.length / 2).toBe(p.length / 3);
    for (let i = 0; i < uvs.length / 2; i++) {
      const size = Math.hypot(p[i * 3], p[i * 3 + 1], p[i * 3 + 2]);
      const at = toSphere(uvs[i * 2 + 1] * 180 - 90, uvs[i * 2] * 360 - 180, size);
      at.forEach((v, k) => expect(v).toBeCloseTo(p[i * 3 + k]));
    }
  });

  it('turns every top triangle outwards and keeps the borders on the sphere', () => {
    const { positions: p } = solid(country('France').polygons, 0.9, 1);
    for (let i = 0; i < p.length; i += 9) {
      if (Math.hypot(p[i], p[i + 1], p[i + 2]) < 0.999 || Math.hypot(p[i + 3], p[i + 4], p[i + 5]) < 0.999) continue;
      const u = [p[i + 3] - p[i], p[i + 4] - p[i + 1], p[i + 5] - p[i + 2]];
      const w = [p[i + 6] - p[i], p[i + 7] - p[i + 1], p[i + 8] - p[i + 2]];
      const n = [u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]];
      expect(n[0] * p[i] + n[1] * p[i + 1] + n[2] * p[i + 2]).toBeGreaterThanOrEqual(0);
    }
    const lines = borders(country('Tunisia').polygons, 1);
    for (let i = 0; i < lines.length; i += 3) expect(Math.hypot(lines[i], lines[i + 1], lines[i + 2])).toBeCloseTo(1);
  });
});
