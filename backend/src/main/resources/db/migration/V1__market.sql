-- Schéma market — le terrain : référentiel BVMT et catalogue des instruments négociables.
-- Généré depuis le modèle de la plateforme ; appliqué par Flyway au démarrage du backend.

CREATE SCHEMA IF NOT EXISTS market;

CREATE TYPE market.instrument_asset_class AS ENUM (
    'EQUITY',
    'FUND'
);

CREATE TYPE market.instrument_status AS ENUM (
    'ACTIVE',
    'HALTED'
);

CREATE TABLE market.instruments (
    id uuid NOT NULL,
    symbol character varying(16) NOT NULL,
    name character varying(120) NOT NULL,
    asset_class market.instrument_asset_class NOT NULL,
    sector character varying(60) NOT NULL,
    quote_currency character varying(3) DEFAULT 'TND'::character varying NOT NULL,
    status market.instrument_status DEFAULT 'ACTIVE'::market.instrument_status NOT NULL,
    price_decimals integer DEFAULT 3 NOT NULL,
    quantity_decimals integer DEFAULT 0 NOT NULL,
    lot_size integer DEFAULT 1 NOT NULL,
    provider_id character varying(40) NOT NULL,
    provider_symbol character varying(32) NOT NULL,
    fictional boolean DEFAULT true NOT NULL,
    metadata jsonb,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp(3) without time zone NOT NULL
);

CREATE TABLE market.market_crisis_episodes (
    id character varying(40) NOT NULL,
    title_fr text NOT NULL,
    start_date date NOT NULL,
    end_date date NOT NULL,
    summary_fr text NOT NULL,
    references_json jsonb DEFAULT '[]'::jsonb NOT NULL,
    instruments_hint jsonb DEFAULT '[]'::jsonb NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE market.market_data_sources (
    id character varying(40) NOT NULL,
    name text NOT NULL,
    kind character varying(40) NOT NULL,
    market character varying(40),
    license_note text,
    homepage_url text,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE market.market_import_batches (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    source_id character varying(40) NOT NULL,
    source_path text,
    started_at timestamp with time zone DEFAULT now() NOT NULL,
    finished_at timestamp with time zone,
    status character varying(20) DEFAULT 'RUNNING'::character varying NOT NULL,
    rows_read bigint DEFAULT 0 NOT NULL,
    rows_inserted bigint DEFAULT 0 NOT NULL,
    rows_updated bigint DEFAULT 0 NOT NULL,
    rows_rejected bigint DEFAULT 0 NOT NULL,
    rows_duplicate bigint DEFAULT 0 NOT NULL,
    quality_json jsonb,
    error_log text,
    content_hash character varying(64)
);

CREATE TABLE market.market_instruments_ext (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    source_id character varying(40) NOT NULL,
    source_symbol character varying(64) NOT NULL,
    isin character varying(16),
    name text NOT NULL,
    exchange character varying(40),
    currency character(3) DEFAULT 'TND'::bpchar NOT NULL,
    asset_class character varying(20) DEFAULT 'EQUITY'::character varying NOT NULL,
    sector character varying(80),
    trading_symbol character varying(16),
    metadata jsonb,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE market.market_macro_observations (
    id bigint NOT NULL,
    source_id character varying(40) NOT NULL,
    series_id character varying(64) NOT NULL,
    obs_date date NOT NULL,
    value_numeric double precision NOT NULL,
    realtime_start date,
    realtime_end date,
    import_batch_id uuid,
    collected_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE SEQUENCE market.market_macro_observations_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE market.market_macro_observations_id_seq OWNED BY market.market_macro_observations.id;

CREATE TABLE market.market_news_items_real (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    source_id character varying(40) NOT NULL,
    external_id character varying(190) NOT NULL,
    title text NOT NULL,
    summary text,
    original_url text,
    published_at timestamp with time zone NOT NULL,
    collected_at timestamp with time zone DEFAULT now() NOT NULL,
    language character varying(8) DEFAULT 'en'::character varying,
    market character varying(40),
    category character varying(60),
    symbols text[],
    verification character varying(40) DEFAULT 'UNVERIFIED'::character varying NOT NULL
);

CREATE TABLE market.market_price_bars (
    id bigint NOT NULL,
    source_id character varying(40) NOT NULL,
    source_symbol character varying(64) NOT NULL,
    session_date date NOT NULL,
    open_millimes bigint,
    high_millimes bigint,
    low_millimes bigint,
    close_millimes bigint NOT NULL,
    volume bigint,
    turnover_millimes bigint,
    trade_count integer,
    quality_flag character varying(40) DEFAULT 'OK'::character varying NOT NULL,
    import_batch_id uuid,
    collected_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE SEQUENCE market.market_price_bars_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE market.market_price_bars_id_seq OWNED BY market.market_price_bars.id;

ALTER TABLE ONLY market.market_macro_observations ALTER COLUMN id SET DEFAULT nextval('market.market_macro_observations_id_seq'::regclass);

ALTER TABLE ONLY market.market_price_bars ALTER COLUMN id SET DEFAULT nextval('market.market_price_bars_id_seq'::regclass);

ALTER TABLE ONLY market.instruments
    ADD CONSTRAINT instruments_pkey PRIMARY KEY (id);

ALTER TABLE ONLY market.market_crisis_episodes
    ADD CONSTRAINT market_crisis_episodes_pkey PRIMARY KEY (id);

ALTER TABLE ONLY market.market_data_sources
    ADD CONSTRAINT market_data_sources_pkey PRIMARY KEY (id);

ALTER TABLE ONLY market.market_import_batches
    ADD CONSTRAINT market_import_batches_pkey PRIMARY KEY (id);

ALTER TABLE ONLY market.market_instruments_ext
    ADD CONSTRAINT market_instruments_ext_pkey PRIMARY KEY (id);

ALTER TABLE ONLY market.market_instruments_ext
    ADD CONSTRAINT market_instruments_ext_source_id_source_symbol_key UNIQUE (source_id, source_symbol);

ALTER TABLE ONLY market.market_macro_observations
    ADD CONSTRAINT market_macro_observations_pkey PRIMARY KEY (id);

ALTER TABLE ONLY market.market_macro_observations
    ADD CONSTRAINT market_macro_observations_source_id_series_id_obs_date_real_key UNIQUE (source_id, series_id, obs_date, realtime_start);

ALTER TABLE ONLY market.market_news_items_real
    ADD CONSTRAINT market_news_items_real_pkey PRIMARY KEY (id);

ALTER TABLE ONLY market.market_news_items_real
    ADD CONSTRAINT market_news_items_real_source_id_external_id_key UNIQUE (source_id, external_id);

ALTER TABLE ONLY market.market_price_bars
    ADD CONSTRAINT market_price_bars_pkey PRIMARY KEY (id);

ALTER TABLE ONLY market.market_price_bars
    ADD CONSTRAINT market_price_bars_source_id_source_symbol_session_date_key UNIQUE (source_id, source_symbol, session_date);

CREATE INDEX idx_market_news_published ON market.market_news_items_real USING btree (published_at DESC);

CREATE INDEX idx_market_price_bars_date ON market.market_price_bars USING btree (session_date);

CREATE INDEX idx_market_price_bars_symbol_date ON market.market_price_bars USING btree (source_symbol, session_date DESC);

CREATE INDEX instruments_asset_class_idx ON market.instruments USING btree (asset_class);

CREATE UNIQUE INDEX instruments_symbol_key ON market.instruments USING btree (symbol);

ALTER TABLE ONLY market.market_import_batches
    ADD CONSTRAINT market_import_batches_source_id_fkey FOREIGN KEY (source_id) REFERENCES market.market_data_sources(id);

ALTER TABLE ONLY market.market_instruments_ext
    ADD CONSTRAINT market_instruments_ext_source_id_fkey FOREIGN KEY (source_id) REFERENCES market.market_data_sources(id);

ALTER TABLE ONLY market.market_macro_observations
    ADD CONSTRAINT market_macro_observations_import_batch_id_fkey FOREIGN KEY (import_batch_id) REFERENCES market.market_import_batches(id);

ALTER TABLE ONLY market.market_macro_observations
    ADD CONSTRAINT market_macro_observations_source_id_fkey FOREIGN KEY (source_id) REFERENCES market.market_data_sources(id);

ALTER TABLE ONLY market.market_news_items_real
    ADD CONSTRAINT market_news_items_real_source_id_fkey FOREIGN KEY (source_id) REFERENCES market.market_data_sources(id);

ALTER TABLE ONLY market.market_price_bars
    ADD CONSTRAINT market_price_bars_import_batch_id_fkey FOREIGN KEY (import_batch_id) REFERENCES market.market_import_batches(id);

ALTER TABLE ONLY market.market_price_bars
    ADD CONSTRAINT market_price_bars_source_id_fkey FOREIGN KEY (source_id) REFERENCES market.market_data_sources(id);

