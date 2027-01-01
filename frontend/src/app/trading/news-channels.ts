/**
 * One news channel. {@link channelId} is a YouTube *channel* id: the `live_stream?channel=` address always leads to
 * that channel's CURRENT live, so a live that ends never breaks the player. No API key, no stored video.
 */
export interface NewsChannel {
  readonly id: string;
  readonly label: string;
  readonly tag: string;
  readonly channelId: string;
  readonly accent: string;
  readonly key: string;
}

/** Every one of them was seen playing on 30/12/2026 (Yahoo Finance and Sky News no longer did). */
export const NEWS_CHANNELS: readonly NewsChannel[] = [
  { id: 'bloomberg', label: 'Bloomberg TV', tag: 'Marchés mondiaux · en anglais', channelId: 'UCIALMKvObZNtJ6AmdCLP7Lg', accent: '#4b8bff', key: 'F1' },
  { id: 'cnbc', label: 'CNBC', tag: 'Marchés américains · en anglais', channelId: 'UCvJJ_dzjViJCoLf5uKUTwoA', accent: '#2fb67d', key: 'F2' },
  { id: 'france24', label: 'France 24', tag: 'Actualité du monde · en français', channelId: 'UCCCPCZNChQdGa9EkATeye4g', accent: '#7c5cff', key: 'F3' },
  { id: 'euronews', label: 'Euronews', tag: 'Actualité européenne · en français', channelId: 'UCW2QcKZiU8aUGg4yxCIditg', accent: '#ff8a3d', key: 'F4' },
  { id: 'aljazeera', label: 'Al Jazeera English', tag: 'Actualité du monde · en anglais', channelId: 'UCNye-wNBqNL5ZzHSJj3l8Bg', accent: '#e0a93b', key: 'F5' },
  { id: 'dw', label: 'DW News', tag: 'International · en anglais', channelId: 'UCknLrEdhRCp1aegoMqRaCZg', accent: '#16c0a0', key: 'F6' },
];
