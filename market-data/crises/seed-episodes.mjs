import { connectAllowedDb } from '../lib.mjs';

const EPISODES = [
  {
    id: 'GFC_2008',
    title_fr: 'Crise financière mondiale 2008–2009',
    start: '2008-09-01',
    end: '2009-06-30',
    summary:
      'Effondrement de Lehman Brothers, stress bancaire mondial. S&P 500 ≈ −57 % pic-creux ; reprise des hauts 2007 seulement vers 2013.',
    refs: [{ label: 'Fed History', url: 'https://www.federalreservehistory.org/essays/great-recession-and-its-aftermath' }],
  },
  {
    id: 'EU_DEBT_2011',
    title_fr: 'Crise de la dette souveraine et turbulences 2011',
    start: '2011-07-01',
    end: '2011-12-31',
    summary:
      'Tensions eurozone et premier downgrade AAA US (S&P). Corrections actions marquées (~20 %) sur l’été–automne 2011.',
    refs: [],
  },
  {
    id: 'CORR_2018',
    title_fr: 'Corrections de marché 2018',
    start: '2018-02-01',
    end: '2018-12-31',
    summary:
      'Volmageddon de février (explosion du VIX) puis bear de fin d’année (~−20 %) lié aux hausses de taux.',
    refs: [],
  },
  {
    id: 'COVID_2020',
    title_fr: 'Krach COVID-19 2020',
    start: '2020-02-19',
    end: '2020-04-30',
    summary:
      'Du pic S&P (~3386, 19 fév) au creux (~2237, 23 mars) : ≈ −34 % en ~33 jours. VIX close record 82,69 (16 mars) ; 4 circuit breakers. Rebond rapide ensuite (records repris vers août).',
    refs: [
      { label: 'S&P Global — 29 Days Later', url: 'https://www.spglobal.com/en/research-insights/market-insights/29-days-later' },
      {
        label: 'Coalition Greenwich — COVID capital markets',
        url: 'https://www.greenwich.com/equities/us-capital-markets-performance-during-covid',
      },
    ],
  },
  {
    id: 'BEAR_2022',
    title_fr: 'Marché baissier et resserrement monétaire 2022',
    start: '2022-01-01',
    end: '2022-12-31',
    summary:
      'Inflation + hausses de taux : S&P ≈ −25 % (janv. → oct.). Actions et obligations baissent ensemble — diversification 60/40 sous stress.',
    refs: [{ label: 'FOMC', url: 'https://www.federalreserve.gov/monetarypolicy/fomccalendars.htm' }],
  },
  {
    id: 'BANK_2023',
    title_fr: 'Turbulences bancaires 2023',
    start: '2023-03-01',
    end: '2023-05-31',
    summary:
      'SVB et banques régionales US : pertes de duration + run de dépôts. Contagion sectorielle brutale, intervention publique.',
    refs: [],
  },
];

const client = await connectAllowedDb();
for (const e of EPISODES) {
  await client.query(
    `INSERT INTO market_crisis_episodes (id, title_fr, start_date, end_date, summary_fr, references_json, instruments_hint)
     VALUES ($1,$2,$3::date,$4::date,$5,$6::jsonb,$7::jsonb)
     ON CONFLICT (id) DO UPDATE SET
       title_fr = EXCLUDED.title_fr,
       start_date = EXCLUDED.start_date,
       end_date = EXCLUDED.end_date,
       summary_fr = EXCLUDED.summary_fr,
       references_json = EXCLUDED.references_json`,
    [e.id, e.title_fr, e.start, e.end, e.summary, JSON.stringify(e.refs), JSON.stringify(['SPX', 'VIX', 'DJI'])],
  );
}
console.log(JSON.stringify({ ok: true, episodes: EPISODES.length }));
await client.end();
