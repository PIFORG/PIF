// Model sheet (?test=model): Inès, Karim, traders, expressions
import { W, H, INK, g, push, pop, translate, scale, reset, text, screenRect, frame } from './toon.js';
import { ines, karim, trader } from './chars.js';

const lab = (s, x, y) => { reset(); text(s, x, y, { font: '800 30px "Baloo 2"', fill: INK }); };
export function test(t, which) {
  frame(t); screenRect('#e9e4d4');
  if (which === 'model') {
    reset(); text('INÈS', 90, 70, { font: '400 54px Bungee', fill: INK, align: 'left' });
    const X = [140, 400, 660, 920];
    const E = [
      ['neutre', {}],
      ['curieuse', { brow: .6, eyeS: 1.08, mouth: { o: 0, sm: .3 } }],
      ['inquiète', { brow: 1, mouth: { o: 0, sm: -.6 }, look: [.4, .2], sweat: .3, nerv: .5 }],
      ['excitée', { brow: .4, eyeS: 1.15, pupil: 3, mouth: { o: .7, sm: .9, w: 1.1 } }],
    ];
    E.forEach(([n, o], i) => { reset(); ines({ x: X[i], y: 900, s: .9, t, ...o }); lab(n, X[i], 940); });
    reset(); text('KARIM', 90, 1010, { font: '400 54px Bungee', fill: INK, align: 'left' });
    const K = [['neutre', {}], ['parle', { mouth: { o: .45, w: .9, sm: -.1 } }], ['geste', { armR: { h: [150, 40], bend: -30, kind: 'open' }, mouth: { o: .3 } }], ['face', { face: -1, lid: .55 }]];
    K.forEach(([n, o], i) => { reset(); karim({ x: X[i] - (o.face === -1 ? -20 : 20), y: 1440, s: .78, t, ...o }); lab(n, X[i], 1480); });
    reset(); text('TRADERS', 90, 1550, { font: '400 54px Bungee', fill: INK, align: 'left' });
    for (let v = 0; v < 4; v++) { reset(); trader(X[v], 1880, .78, v, { o: .7, look: [.3, -.2] }); }
  } else if (which === 'close') {
    reset(); ines({ x: 470, y: 2400, s: 3.4, t, brow: .6, eyeS: 1.05, mouth: { o: .25, sm: .3 }, noLegs: true });
  } else if (which === 'kclose') {
    reset(); karim({ x: 560, y: 1900, s: 3.4, face: -1, t, mouth: { o: .3, w: .9 } });
  }
}
