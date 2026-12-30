import { facing, graticule, nearestTurn, toSphere } from './globe-math';
import { PLACES } from './places';

/** Applies the globe's rotation: around y (yaw), then around x (pitch). */
function rotate([x, y, z]: number[], yaw: number, pitch: number): number[] {
  const x1 = x * Math.cos(yaw) + z * Math.sin(yaw);
  const z1 = -x * Math.sin(yaw) + z * Math.cos(yaw);
  return [x1, y * Math.cos(pitch) - z1 * Math.sin(pitch), y * Math.sin(pitch) + z1 * Math.cos(pitch)];
}

describe('globe geometry', () => {
  it('puts the north pole up and longitude 0 in front', () => {
    expect(toSphere(90, 0)[1]).toBeCloseTo(1);
    expect(toSphere(0, 0)[2]).toBeCloseTo(1);
    expect(toSphere(0, 90)[0]).toBeCloseTo(1);
  });

  it.each(PLACES)('turns $city to the centre of the visible face', ({ lat, lon }) => {
    const { yaw, pitch } = facing(lat, lon);
    const [x, y, z] = rotate(toSphere(lat, lon), yaw, pitch);
    expect(x).toBeCloseTo(0);
    expect(y).toBeCloseTo(0);
    expect(z).toBeCloseTo(1);
  });

  it('never turns more than half a turn', () => {
    for (const from of [-20, -3, 0, 4, 50]) {
      expect(Math.abs(nearestTurn(from, 1) - from)).toBeLessThanOrEqual(Math.PI + 1e-9);
    }
  });

  it('draws the graticule on the sphere', () => {
    const points = graticule(30, 2);
    expect(points.length % 6).toBe(0);
    for (let i = 0; i < points.length; i += 3) {
      expect(Math.hypot(points[i], points[i + 1], points[i + 2])).toBeCloseTo(2);
    }
  });
});
