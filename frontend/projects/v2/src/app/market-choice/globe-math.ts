/** Geometry of the globe: longitude 0 faces the viewer (+z), north is up (+y). Angles in degrees unless noted. */
const RAD = Math.PI / 180;

export type Vec3 = [number, number, number];

export function toSphere(lat: number, lon: number, radius = 1): Vec3 {
  const c = Math.cos(lat * RAD) * radius;
  return [c * Math.sin(lon * RAD), Math.sin(lat * RAD) * radius, c * Math.cos(lon * RAD)];
}

/** Place on a world map stretched over 2:1 (longitude -180 on the left, south pole at the bottom), from 0 to 1. */
export function onMap(lat: number, lon: number): [number, number] {
  return [(lon + 180) / 360, (lat + 90) / 180];
}

/** Rotation (radians, applied around y then x) that brings a place to the centre of the visible face. */
export function facing(lat: number, lon: number): { yaw: number; pitch: number } {
  return { yaw: -lon * RAD, pitch: lat * RAD };
}

/** Target angle equal to `to` modulo a full turn, reached from `from` by the shortest way (radians). */
export function nearestTurn(from: number, to: number): number {
  const turn = 2 * Math.PI;
  return to + Math.round((from - to) / turn) * turn;
}

/** Latitude and longitude lines every `step` degrees, as pairs of points for line segments. */
export function graticule(step: number, radius: number, resolution = 4): number[] {
  const out: number[] = [];
  const segment = (a: Vec3, b: Vec3) => out.push(...a, ...b);
  for (let lon = -180; lon < 180; lon += step) {
    for (let lat = -90; lat < 90; lat += resolution) {
      const next = Math.min(90, lat + resolution);
      segment(toSphere(lat, lon, radius), toSphere(next, lon, radius));
    }
  }
  for (let lat = -90 + step; lat < 90; lat += step) {
    for (let lon = -180; lon < 180; lon += resolution) {
      segment(toSphere(lat, lon, radius), toSphere(lat, lon + resolution, radius));
    }
  }
  return out;
}
