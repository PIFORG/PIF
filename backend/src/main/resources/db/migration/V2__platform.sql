-- Schéma platform — utilisateurs, portefeuilles, ordres, apprentissage, salles et administration.
-- Généré depuis le modèle de la plateforme ; appliqué par Flyway au démarrage du backend.

CREATE SCHEMA IF NOT EXISTS platform;

CREATE EXTENSION IF NOT EXISTS citext WITH SCHEMA platform;

CREATE TYPE platform.actuarial_scenario_kind AS ENUM (
    'PRICING'
);

CREATE TYPE platform.audit_outcome AS ENUM (
    'SUCCESS',
    'FAILURE',
    'DENIED'
);

CREATE TYPE platform.auth_token_type AS ENUM (
    'EMAIL_VERIFICATION',
    'PASSWORD_RESET',
    'EMAIL_CHANGE',
    'REFRESH_TOKEN',
    'MFA_LOGIN_CHALLENGE'
);

CREATE TYPE platform.cash_entry_type AS ENUM (
    'DEPOSIT',
    'WITHDRAWAL',
    'BUY',
    'SELL'
);

CREATE TYPE platform.experience_level AS ENUM (
    'BEGINNER',
    'INTERMEDIATE',
    'ADVANCED'
);

CREATE TYPE platform.learning_session_kind AS ENUM (
    'MISSION',
    'REPLAY'
);

CREATE TYPE platform.learning_session_status AS ENUM (
    'ACTIVE',
    'COMPLETED',
    'FAILED',
    'ABANDONED'
);

CREATE TYPE platform.trading_order_side AS ENUM (
    'BUY',
    'SELL'
);

CREATE TYPE platform.trading_order_status AS ENUM (
    'OPEN',
    'PARTIALLY_FILLED',
    'FILLED',
    'CANCELLED',
    'REJECTED',
    'EXPIRED'
);

CREATE TYPE platform.trading_order_type AS ENUM (
    'MARKET',
    'LIMIT',
    'STOP',
    'TAKE_PROFIT'
);

CREATE TYPE platform.trading_portfolio_status AS ENUM (
    'ACTIVE',
    'CLOSED'
);

CREATE TYPE platform.user_role AS ENUM (
    'INVESTOR',
    'ADMIN'
);

CREATE TYPE platform.user_status AS ENUM (
    'PENDING_VERIFICATION',
    'ACTIVE',
    'SUSPENDED',
    'DEACTIVATED',
    'PENDING_DELETION'
);

CREATE TYPE platform.valuation_snapshot_kind AS ENUM (
    'OPENING',
    'CASH_FLOW',
    'POST_TRADE'
);

CREATE TABLE platform.actuarial_reserving_runs (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    label character varying(80) NOT NULL,
    model_version character varying(40) NOT NULL,
    currency character varying(3) DEFAULT 'TND'::character varying NOT NULL,
    first_origin integer NOT NULL,
    origin_count integer NOT NULL,
    valuation_year integer NOT NULL,
    data_checksum character(64) NOT NULL,
    inputs jsonb NOT NULL,
    results jsonb NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT actuarial_reserving_runs_checksum_check CHECK ((data_checksum ~ '^[0-9a-f]{64}$'::text)),
    CONSTRAINT actuarial_reserving_runs_first_origin_check CHECK (((first_origin >= 1950) AND (first_origin <= 2100))),
    CONSTRAINT actuarial_reserving_runs_origin_count_check CHECK (((origin_count >= 3) AND (origin_count <= 25))),
    CONSTRAINT actuarial_reserving_runs_valuation_year_check CHECK ((valuation_year = ((first_origin + origin_count) - 1)))
);

CREATE TABLE platform.actuarial_scenarios (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    name character varying(80) NOT NULL,
    kind platform.actuarial_scenario_kind NOT NULL,
    model_version character varying(40) NOT NULL,
    currency character varying(3) DEFAULT 'TND'::character varying NOT NULL,
    inputs jsonb NOT NULL,
    results jsonb NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp(3) without time zone NOT NULL
);

CREATE TABLE platform.actuarial_simulation_runs (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    label character varying(80),
    engine_version character varying(40) NOT NULL,
    currency character varying(3) DEFAULT 'TND'::character varying NOT NULL,
    seed integer NOT NULL,
    simulations integer NOT NULL,
    duration_ms integer NOT NULL,
    inputs jsonb NOT NULL,
    results jsonb NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT actuarial_simulation_runs_duration_check CHECK ((duration_ms >= 0)),
    CONSTRAINT actuarial_simulation_runs_seed_check CHECK ((seed >= 1)),
    CONSTRAINT actuarial_simulation_runs_simulations_check CHECK (((simulations >= 1000) AND (simulations <= 200000)))
);

CREATE TABLE platform.audit_events (
    id uuid NOT NULL,
    actor_user_id uuid,
    subject_user_id uuid,
    event_type character varying(80) NOT NULL,
    outcome platform.audit_outcome NOT NULL,
    correlation_id character varying(64),
    context jsonb,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE platform.auth_sessions (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    last_seen_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    expires_at timestamp(3) without time zone NOT NULL,
    revoked_at timestamp(3) without time zone,
    revoked_reason character varying(120),
    user_agent character varying(512),
    ip_digest character varying(64),
    device_label character varying(120)
);

CREATE TABLE platform.auth_tokens (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    session_id uuid,
    type platform.auth_token_type NOT NULL,
    token_hash text NOT NULL,
    expires_at timestamp(3) without time zone NOT NULL,
    used_at timestamp(3) without time zone,
    revoked_at timestamp(3) without time zone,
    replaced_by_id uuid,
    pending_email platform.citext,
    last_used_at timestamp(3) without time zone,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE platform.competency_observations (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    session_id uuid NOT NULL,
    competency character varying(40) NOT NULL,
    score double precision NOT NULL,
    weight double precision NOT NULL,
    assisted boolean NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE platform.echo_alerts (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    fingerprint character varying(160) NOT NULL,
    code character varying(40) NOT NULL,
    severity character varying(8) NOT NULL,
    title character varying(160) NOT NULL,
    message character varying(1000) NOT NULL,
    evidence jsonb DEFAULT '{}'::jsonb NOT NULL,
    action jsonb,
    status character varying(10) DEFAULT 'ACTIVE'::character varying NOT NULL,
    read_at timestamp(3) without time zone,
    created_at timestamp(3) without time zone DEFAULT (now() AT TIME ZONE 'UTC'::text) NOT NULL,
    last_seen_at timestamp(3) without time zone DEFAULT (now() AT TIME ZONE 'UTC'::text) NOT NULL,
    resolved_at timestamp(3) without time zone,
    CONSTRAINT echo_alerts_severity_chk CHECK (((severity)::text = ANY (ARRAY[('INFO'::character varying)::text, ('WARNING'::character varying)::text, ('CRITICAL'::character varying)::text]))),
    CONSTRAINT echo_alerts_status_chk CHECK (((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('RESOLVED'::character varying)::text, ('DISMISSED'::character varying)::text])))
);

CREATE TABLE platform.echo_conversations (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    title character varying(120) NOT NULL,
    state jsonb DEFAULT '{}'::jsonb NOT NULL,
    created_at timestamp(3) without time zone DEFAULT (now() AT TIME ZONE 'UTC'::text) NOT NULL,
    updated_at timestamp(3) without time zone DEFAULT (now() AT TIME ZONE 'UTC'::text) NOT NULL
);

CREATE TABLE platform.echo_decisions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    portfolio_id uuid,
    symbol character varying(32),
    side character varying(4),
    quantity numeric(20,6),
    intent character varying(24) NOT NULL,
    intent_note character varying(500),
    hypothesis character varying(500),
    snapshot jsonb DEFAULT '{}'::jsonb NOT NULL,
    status character varying(12) DEFAULT 'OPEN'::character varying NOT NULL,
    observation character varying(1000),
    review jsonb,
    created_at timestamp(3) without time zone DEFAULT (now() AT TIME ZONE 'UTC'::text) NOT NULL,
    updated_at timestamp(3) without time zone DEFAULT (now() AT TIME ZONE 'UTC'::text) NOT NULL,
    CONSTRAINT echo_decisions_intent_chk CHECK (((intent)::text = ANY (ARRAY[('MOYEN_TERME'::character varying)::text, ('REDUCTION_RISQUE'::character varying)::text, ('DIVERSIFICATION'::character varying)::text, ('HYPOTHESE_HAUSSE'::character varying)::text, ('PEDAGOGIQUE'::character varying)::text, ('AUTRE'::character varying)::text]))),
    CONSTRAINT echo_decisions_side_chk CHECK (((side IS NULL) OR ((side)::text = ANY (ARRAY[('BUY'::character varying)::text, ('SELL'::character varying)::text])))),
    CONSTRAINT echo_decisions_status_chk CHECK (((status)::text = ANY (ARRAY[('OPEN'::character varying)::text, ('REVIEWED'::character varying)::text])))
);

CREATE TABLE platform.echo_messages (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    conversation_id uuid NOT NULL,
    user_id uuid NOT NULL,
    role character varying(8) NOT NULL,
    content text NOT NULL,
    intent character varying(40),
    payload jsonb,
    created_at timestamp(3) without time zone DEFAULT (now() AT TIME ZONE 'UTC'::text) NOT NULL,
    CONSTRAINT echo_messages_content_len CHECK ((char_length(content) <= 8000)),
    CONSTRAINT echo_messages_role_chk CHECK (((role)::text = ANY (ARRAY[('USER'::character varying)::text, ('ECHO'::character varying)::text])))
);

CREATE TABLE platform.echo_preferences (
    user_id uuid NOT NULL,
    memory_enabled boolean DEFAULT false NOT NULL,
    voice_enabled boolean DEFAULT false NOT NULL,
    proactive_voice boolean DEFAULT false NOT NULL,
    alerts_enabled boolean DEFAULT true NOT NULL,
    help_level character varying(16) DEFAULT 'INTERMEDIAIRE'::character varying NOT NULL,
    updated_at timestamp(3) without time zone DEFAULT (now() AT TIME ZONE 'UTC'::text) NOT NULL,
    CONSTRAINT echo_preferences_help_chk CHECK (((help_level)::text = ANY (ARRAY[('DEBUTANT'::character varying)::text, ('INTERMEDIAIRE'::character varying)::text, ('AVANCE'::character varying)::text])))
);

CREATE TABLE platform.learning_assessments (
    id uuid NOT NULL,
    session_id uuid NOT NULL,
    user_id uuid NOT NULL,
    mission_slug character varying(80) NOT NULL,
    mission_version integer NOT NULL,
    engine_version character varying(32) NOT NULL,
    total double precision NOT NULL,
    passed boolean NOT NULL,
    assisted boolean NOT NULL,
    result jsonb NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE platform.learning_commands (
    id uuid NOT NULL,
    session_id uuid NOT NULL,
    seq integer NOT NULL,
    type character varying(32) NOT NULL,
    payload jsonb NOT NULL,
    idempotency_key character varying(80) NOT NULL,
    outcome character varying(16) NOT NULL,
    step integer NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE platform.learning_events (
    id uuid NOT NULL,
    session_id uuid NOT NULL,
    ordinal integer NOT NULL,
    command_seq integer NOT NULL,
    type character varying(40) NOT NULL,
    step integer NOT NULL,
    data jsonb NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE platform.learning_sessions (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    mission_slug character varying(80) NOT NULL,
    mission_version integer NOT NULL,
    kind platform.learning_session_kind DEFAULT 'MISSION'::platform.learning_session_kind NOT NULL,
    status platform.learning_session_status DEFAULT 'ACTIVE'::platform.learning_session_status NOT NULL,
    parent_session_id uuid,
    branch_from_seq integer,
    last_seq integer DEFAULT 0 NOT NULL,
    current_step integer DEFAULT 0 NOT NULL,
    equity_millimes bigint,
    mentor_mode character varying(16) NOT NULL,
    assisted boolean DEFAULT false NOT NULL,
    started_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp(3) without time zone NOT NULL,
    ended_at timestamp(3) without time zone
);

CREATE TABLE platform.market_room_decision_votes (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    decision_id uuid NOT NULL,
    member_id uuid NOT NULL,
    vote character varying(8) NOT NULL,
    note text,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT market_room_decision_votes_chk CHECK (((vote)::text = ANY (ARRAY[('FOR'::character varying)::text, ('AGAINST'::character varying)::text, ('ABSTAIN'::character varying)::text])))
);

CREATE TABLE platform.market_room_decisions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    room_id uuid NOT NULL,
    team_id uuid,
    proposer_member_id uuid NOT NULL,
    symbol character varying(40) NOT NULL,
    side character varying(4) NOT NULL,
    order_type character varying(16) DEFAULT 'MARKET'::character varying NOT NULL,
    quantity integer NOT NULL,
    limit_price numeric(18,6),
    rationale text NOT NULL,
    risk_note text,
    status character varying(16) DEFAULT 'PROPOSED'::character varying NOT NULL,
    votes_for integer DEFAULT 0 NOT NULL,
    votes_against integer DEFAULT 0 NOT NULL,
    votes_required integer DEFAULT 1 NOT NULL,
    executed_order_id uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    resolved_at timestamp with time zone,
    CONSTRAINT market_room_decisions_side_chk CHECK (((side)::text = ANY (ARRAY[('BUY'::character varying)::text, ('SELL'::character varying)::text]))),
    CONSTRAINT market_room_decisions_status_chk CHECK (((status)::text = ANY (ARRAY[('PROPOSED'::character varying)::text, ('APPROVED'::character varying)::text, ('REJECTED'::character varying)::text, ('EXECUTED'::character varying)::text, ('CANCELLED'::character varying)::text])))
);

CREATE TABLE platform.market_room_events (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    room_id uuid NOT NULL,
    seq bigint NOT NULL,
    type character varying(48) NOT NULL,
    actor_user_id uuid,
    payload_json jsonb DEFAULT '{}'::jsonb NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE platform.market_room_ledger (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    room_id uuid NOT NULL,
    member_id uuid NOT NULL,
    kind character varying(32) NOT NULL,
    amount_millimes bigint DEFAULT 0 NOT NULL,
    points_delta integer DEFAULT 0 NOT NULL,
    balance_cash_after bigint,
    balance_debt_after bigint,
    balance_points_after integer,
    idempotency_key character varying(80),
    note text,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE platform.market_room_members (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    room_id uuid NOT NULL,
    user_id uuid NOT NULL,
    role character varying(16) DEFAULT 'PLAYER'::character varying NOT NULL,
    display_name text NOT NULL,
    portfolio_id uuid,
    learning_points integer DEFAULT 0 NOT NULL,
    credit_debt_millimes bigint DEFAULT 0 NOT NULL,
    credit_drawn_millimes bigint DEFAULT 0 NOT NULL,
    converted_capital_millimes bigint DEFAULT 0 NOT NULL,
    trading_locked boolean DEFAULT false NOT NULL,
    lock_reason text,
    pedagogical_level character varying(24) DEFAULT 'BEGINNER'::character varying NOT NULL,
    last_conversion_at timestamp with time zone,
    joined_at timestamp with time zone DEFAULT now() NOT NULL,
    left_at timestamp with time zone,
    convertible_points integer DEFAULT 0 NOT NULL,
    function_role character varying(24),
    team_id uuid,
    CONSTRAINT market_room_members_function_role_chk CHECK (((function_role IS NULL) OR ((function_role)::text = ANY (ARRAY[('ANALYST'::character varying)::text, ('TRADER'::character varying)::text, ('RISK_MANAGER'::character varying)::text, ('PORTFOLIO_MANAGER'::character varying)::text])))),
    CONSTRAINT market_room_members_role_chk CHECK (((role)::text = ANY (ARRAY[('HOST'::character varying)::text, ('PLAYER'::character varying)::text, ('FACILITATOR'::character varying)::text, ('SPECTATOR'::character varying)::text])))
);

CREATE TABLE platform.market_room_messages (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    room_id uuid NOT NULL,
    sender_user_id uuid NOT NULL,
    body text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    deleted_at timestamp with time zone
);

CREATE TABLE platform.market_room_rewards (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    room_id uuid NOT NULL,
    member_id uuid NOT NULL,
    source_kind character varying(40) NOT NULL,
    source_ref character varying(120) NOT NULL,
    points_awarded integer NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE platform.market_room_score_snapshots (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    room_id uuid NOT NULL,
    member_id uuid NOT NULL,
    ipg numeric(6,2) NOT NULL,
    performance_score numeric(6,2) NOT NULL,
    risk_score numeric(6,2) NOT NULL,
    knowledge_score numeric(6,2) NOT NULL,
    discipline_score numeric(6,2) NOT NULL,
    cooperation_score numeric(6,2) NOT NULL,
    trading_return_pct numeric(10,4),
    explanation_json jsonb DEFAULT '{}'::jsonb NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE platform.market_room_teams (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    room_id uuid NOT NULL,
    name text DEFAULT 'Comité'::text NOT NULL,
    portfolio_id uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE platform.market_rooms (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    code character varying(12) NOT NULL,
    title text NOT NULL,
    description text,
    visibility character varying(16) DEFAULT 'PUBLIC'::character varying NOT NULL,
    mode character varying(24) DEFAULT 'LEARNING'::character varying NOT NULL,
    status character varying(24) DEFAULT 'LOBBY'::character varying NOT NULL,
    host_user_id uuid NOT NULL,
    rules_json jsonb DEFAULT '{}'::jsonb NOT NULL,
    market_scope character varying(16) DEFAULT 'FICTIONAL'::character varying NOT NULL,
    crisis_episode_id character varying(40),
    sim_clock_date date,
    sim_started_at timestamp with time zone,
    sim_ended_at timestamp with time zone,
    paused_at timestamp with time zone,
    event_seq bigint DEFAULT 0 NOT NULL,
    max_participants integer DEFAULT 12 NOT NULL,
    invite_expires_at timestamp with time zone,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT market_rooms_mode_chk CHECK (((mode)::text = ANY (ARRAY[('LEARNING'::character varying)::text, ('COMPETITION'::character varying)::text, ('CLASSROOM'::character varying)::text, ('PRACTICE'::character varying)::text]))),
    CONSTRAINT market_rooms_scope_chk CHECK (((market_scope)::text = ANY (ARRAY[('FICTIONAL'::character varying)::text, ('TN'::character varying)::text, ('US'::character varying)::text, ('MIXED'::character varying)::text, ('HISTORICAL'::character varying)::text]))),
    CONSTRAINT market_rooms_status_chk CHECK (((status)::text = ANY (ARRAY[('LOBBY'::character varying)::text, ('ACTIVE'::character varying)::text, ('PAUSED'::character varying)::text, ('ENDED'::character varying)::text]))),
    CONSTRAINT market_rooms_visibility_chk CHECK (((visibility)::text = ANY (ARRAY[('PUBLIC'::character varying)::text, ('PRIVATE'::character varying)::text])))
);

CREATE TABLE platform.mentor_interactions (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    session_id uuid NOT NULL,
    mode character varying(16) NOT NULL,
    source character varying(16) NOT NULL,
    rule_id character varying(64) NOT NULL,
    step integer NOT NULL,
    response jsonb NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE platform.mfa_recovery_codes (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    code_hash text NOT NULL,
    used_at timestamp(3) without time zone,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE platform.order_book_orders (
    id uuid NOT NULL,
    symbol character varying(40) NOT NULL,
    user_id uuid NOT NULL,
    portfolio_id uuid NOT NULL,
    side character varying(4) NOT NULL,
    type character varying(8) NOT NULL,
    limit_price_millimes bigint,
    quantity integer NOT NULL,
    filled_quantity integer DEFAULT 0 NOT NULL,
    status character varying(10) DEFAULT 'OPEN'::character varying NOT NULL,
    status_reason character varying(200),
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT order_book_orders_limit_chk CHECK (((((type)::text = 'LIMIT'::text) AND (limit_price_millimes > 0)) OR (((type)::text = 'MARKET'::text) AND (limit_price_millimes IS NULL)))),
    CONSTRAINT order_book_orders_qty_chk CHECK (((quantity > 0) AND (filled_quantity >= 0) AND (filled_quantity <= quantity))),
    CONSTRAINT order_book_orders_side_chk CHECK (((side)::text = ANY (ARRAY[('BUY'::character varying)::text, ('SELL'::character varying)::text]))),
    CONSTRAINT order_book_orders_status_chk CHECK (((status)::text = ANY (ARRAY[('OPEN'::character varying)::text, ('PARTIAL'::character varying)::text, ('FILLED'::character varying)::text, ('CANCELLED'::character varying)::text]))),
    CONSTRAINT order_book_orders_type_chk CHECK (((type)::text = ANY (ARRAY[('MARKET'::character varying)::text, ('LIMIT'::character varying)::text])))
);

CREATE TABLE platform.order_book_trades (
    id uuid NOT NULL,
    symbol character varying(40) NOT NULL,
    buy_order_id uuid NOT NULL,
    sell_order_id uuid NOT NULL,
    price_millimes bigint NOT NULL,
    quantity integer NOT NULL,
    executed_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT order_book_trades_price_chk CHECK ((price_millimes > 0)),
    CONSTRAINT order_book_trades_qty_chk CHECK ((quantity > 0))
);

CREATE TABLE platform.platform_admin_flags (
    key text NOT NULL,
    value text NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE platform.platform_challenge_entries (
    challenge_id text NOT NULL,
    user_id text NOT NULL,
    display_name text NOT NULL,
    score double precision,
    final_equity double precision,
    joined_at timestamp with time zone NOT NULL,
    submitted_at timestamp with time zone
);

CREATE TABLE platform.platform_challenges (
    id text NOT NULL,
    title text NOT NULL,
    description text NOT NULL,
    starting_capital double precision NOT NULL,
    created_by text NOT NULL,
    created_at timestamp with time zone NOT NULL,
    open boolean DEFAULT true NOT NULL
);

CREATE TABLE platform.platform_news_items (
    id text NOT NULL,
    title text NOT NULL,
    summary text NOT NULL,
    symbol text,
    sector text,
    published_at timestamp with time zone NOT NULL,
    payload jsonb NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE platform.portfolio_cash_entries (
    id uuid NOT NULL,
    portfolio_id uuid NOT NULL,
    type platform.cash_entry_type NOT NULL,
    amount_millimes bigint NOT NULL,
    balance_after_millimes bigint NOT NULL,
    execution_id uuid,
    description character varying(160) NOT NULL,
    occurred_at timestamp(3) without time zone NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    sequence integer NOT NULL,
    CONSTRAINT portfolio_cash_entries_sequence_check CHECK ((sequence >= 1))
);

CREATE TABLE platform.portfolio_positions (
    id uuid NOT NULL,
    portfolio_id uuid NOT NULL,
    instrument_id uuid NOT NULL,
    quantity integer NOT NULL,
    cost_basis_millimes bigint NOT NULL,
    opened_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp(3) without time zone NOT NULL,
    CONSTRAINT portfolio_positions_quantity_positive CHECK (((quantity > 0) AND (cost_basis_millimes >= 0)))
);

CREATE TABLE platform.portfolio_valuation_snapshots (
    id uuid NOT NULL,
    portfolio_id uuid NOT NULL,
    kind platform.valuation_snapshot_kind NOT NULL,
    equity_millimes bigint NOT NULL,
    cash_millimes bigint NOT NULL,
    positions_value_millimes bigint NOT NULL,
    net_contributions_millimes bigint NOT NULL,
    external_flow_millimes bigint DEFAULT 0 NOT NULL,
    as_of timestamp(3) without time zone NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE TABLE platform.story_comments (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    story_slug character varying(80) NOT NULL,
    body character varying(500) NOT NULL,
    status character varying(16) NOT NULL,
    vote character varying(8),
    created_at timestamp(3) without time zone DEFAULT (now() AT TIME ZONE 'UTC'::text) NOT NULL,
    moderated_at timestamp(3) without time zone
);

CREATE TABLE platform.story_likes (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    story_slug character varying(80) NOT NULL,
    created_at timestamp(3) without time zone DEFAULT (now() AT TIME ZONE 'UTC'::text) NOT NULL
);

CREATE TABLE platform.story_progress (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    story_slug character varying(80) NOT NULL,
    story_version integer NOT NULL,
    position_ms integer DEFAULT 0 NOT NULL,
    completed boolean DEFAULT false NOT NULL,
    completed_at timestamp(3) without time zone,
    reflection character varying(32),
    updated_at timestamp(3) without time zone NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    scene_id character varying(40),
    completed_version integer
);

CREATE TABLE platform.trading_executions (
    id uuid NOT NULL,
    order_id uuid NOT NULL,
    portfolio_id uuid NOT NULL,
    instrument_id uuid NOT NULL,
    side platform.trading_order_side NOT NULL,
    quantity integer NOT NULL,
    price_millimes bigint NOT NULL,
    notional_millimes bigint NOT NULL,
    fee_millimes bigint NOT NULL,
    spread_cost_millimes bigint NOT NULL,
    realized_pnl_millimes bigint NOT NULL,
    quote_mid_millimes bigint NOT NULL,
    quote_bid_millimes bigint NOT NULL,
    quote_ask_millimes bigint NOT NULL,
    provider_id character varying(40) NOT NULL,
    executed_at timestamp(3) without time zone NOT NULL,
    recorded_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    sequence integer NOT NULL,
    CONSTRAINT trading_executions_amounts_valid CHECK (((quantity > 0) AND (price_millimes > 0) AND (fee_millimes >= 0))),
    CONSTRAINT trading_executions_sequence_check CHECK ((sequence >= 1))
);

CREATE TABLE platform.trading_orders (
    id uuid NOT NULL,
    portfolio_id uuid NOT NULL,
    instrument_id uuid NOT NULL,
    client_order_id character varying(80) NOT NULL,
    request_hash character varying(64) NOT NULL,
    side platform.trading_order_side NOT NULL,
    type platform.trading_order_type NOT NULL,
    quantity integer NOT NULL,
    limit_price_millimes bigint,
    stop_price_millimes bigint,
    triggered boolean DEFAULT false NOT NULL,
    status platform.trading_order_status NOT NULL,
    filled_quantity integer DEFAULT 0 NOT NULL,
    average_price_millimes bigint,
    rejection_code character varying(40),
    status_reason character varying(240),
    quote_mid_millimes bigint NOT NULL,
    quote_bid_millimes bigint NOT NULL,
    quote_ask_millimes bigint NOT NULL,
    quote_as_of timestamp(3) without time zone NOT NULL,
    provider_id character varying(40) NOT NULL,
    expires_at timestamp(3) without time zone,
    submitted_at timestamp(3) without time zone NOT NULL,
    closed_at timestamp(3) without time zone,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp(3) without time zone NOT NULL,
    sequence integer NOT NULL,
    CONSTRAINT trading_orders_quantity_range CHECK (((quantity > 0) AND ((filled_quantity >= 0) AND (filled_quantity <= quantity)))),
    CONSTRAINT trading_orders_sequence_check CHECK ((sequence >= 1))
);

CREATE TABLE platform.trading_portfolios (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    name character varying(60) NOT NULL,
    base_currency character varying(3) DEFAULT 'TND'::character varying NOT NULL,
    status platform.trading_portfolio_status DEFAULT 'ACTIVE'::platform.trading_portfolio_status NOT NULL,
    initial_capital_millimes bigint NOT NULL,
    cash_millimes bigint NOT NULL,
    net_contributions_millimes bigint NOT NULL,
    realized_pnl_millimes bigint DEFAULT 0 NOT NULL,
    fees_paid_millimes bigint DEFAULT 0 NOT NULL,
    spread_cost_millimes bigint DEFAULT 0 NOT NULL,
    max_position_weight_pct integer DEFAULT 50 NOT NULL,
    version integer DEFAULT 0 NOT NULL,
    matched_through timestamp(3) without time zone NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp(3) without time zone NOT NULL,
    CONSTRAINT trading_portfolios_cash_non_negative CHECK ((cash_millimes >= 0)),
    CONSTRAINT trading_portfolios_weight_limit_range CHECK (((max_position_weight_pct >= 1) AND (max_position_weight_pct <= 100)))
);

CREATE TABLE platform.user_preferences (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    preferred_currency character varying(3) DEFAULT 'USD'::character varying NOT NULL,
    timezone character varying(64) DEFAULT 'UTC'::character varying NOT NULL,
    chart_theme character varying(32) DEFAULT 'trading_desk'::character varying NOT NULL,
    notify_email_security boolean DEFAULT true NOT NULL,
    notify_market_digest boolean DEFAULT false NOT NULL,
    training_difficulty character varying(32) DEFAULT 'adaptive'::character varying NOT NULL,
    reduce_motion boolean DEFAULT false NOT NULL,
    high_contrast boolean DEFAULT false NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp(3) without time zone NOT NULL
);

CREATE TABLE platform.users (
    id uuid NOT NULL,
    email platform.citext NOT NULL,
    first_name character varying(80) NOT NULL,
    last_name character varying(80) NOT NULL,
    password_hash text NOT NULL,
    role platform.user_role DEFAULT 'INVESTOR'::platform.user_role NOT NULL,
    experience_level platform.experience_level DEFAULT 'BEGINNER'::platform.experience_level NOT NULL,
    email_verified boolean DEFAULT false NOT NULL,
    email_verified_at timestamp(3) without time zone,
    password_changed_at timestamp(3) without time zone,
    status platform.user_status DEFAULT 'PENDING_VERIFICATION'::platform.user_status NOT NULL,
    failed_login_count integer DEFAULT 0 NOT NULL,
    locked_until timestamp(3) without time zone,
    mfa_enabled boolean DEFAULT false NOT NULL,
    mfa_verified_at timestamp(3) without time zone,
    mfa_secret_encrypted text,
    mfa_secret_key_version integer,
    mfa_pending_secret_encrypted text,
    mfa_last_accepted_step bigint,
    security_version integer DEFAULT 0 NOT NULL,
    deleted_at timestamp(3) without time zone,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp(3) without time zone NOT NULL,
    last_login_at timestamp(3) without time zone,
    last_active_at timestamp(3) without time zone,
    mfa_pending_created_at timestamp(3) without time zone
);

CREATE TABLE platform.watchlist_items (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    instrument_id uuid NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);

ALTER TABLE ONLY platform.actuarial_reserving_runs
    ADD CONSTRAINT actuarial_reserving_runs_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.actuarial_scenarios
    ADD CONSTRAINT actuarial_scenarios_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.actuarial_simulation_runs
    ADD CONSTRAINT actuarial_simulation_runs_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.audit_events
    ADD CONSTRAINT audit_events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.auth_sessions
    ADD CONSTRAINT auth_sessions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.auth_tokens
    ADD CONSTRAINT auth_tokens_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.competency_observations
    ADD CONSTRAINT competency_observations_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.echo_alerts
    ADD CONSTRAINT echo_alerts_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.echo_conversations
    ADD CONSTRAINT echo_conversations_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.echo_decisions
    ADD CONSTRAINT echo_decisions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.echo_messages
    ADD CONSTRAINT echo_messages_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.echo_preferences
    ADD CONSTRAINT echo_preferences_pkey PRIMARY KEY (user_id);

ALTER TABLE ONLY platform.learning_assessments
    ADD CONSTRAINT learning_assessments_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.learning_commands
    ADD CONSTRAINT learning_commands_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.learning_events
    ADD CONSTRAINT learning_events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.learning_sessions
    ADD CONSTRAINT learning_sessions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.market_room_decision_votes
    ADD CONSTRAINT market_room_decision_votes_decision_id_member_id_key UNIQUE (decision_id, member_id);

ALTER TABLE ONLY platform.market_room_decision_votes
    ADD CONSTRAINT market_room_decision_votes_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.market_room_decisions
    ADD CONSTRAINT market_room_decisions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.market_room_events
    ADD CONSTRAINT market_room_events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.market_room_events
    ADD CONSTRAINT market_room_events_room_id_seq_key UNIQUE (room_id, seq);

ALTER TABLE ONLY platform.market_room_ledger
    ADD CONSTRAINT market_room_ledger_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.market_room_ledger
    ADD CONSTRAINT market_room_ledger_room_id_idempotency_key_key UNIQUE (room_id, idempotency_key);

ALTER TABLE ONLY platform.market_room_members
    ADD CONSTRAINT market_room_members_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.market_room_members
    ADD CONSTRAINT market_room_members_room_id_user_id_key UNIQUE (room_id, user_id);

ALTER TABLE ONLY platform.market_room_messages
    ADD CONSTRAINT market_room_messages_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.market_room_rewards
    ADD CONSTRAINT market_room_rewards_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.market_room_rewards
    ADD CONSTRAINT market_room_rewards_room_id_member_id_source_kind_source_re_key UNIQUE (room_id, member_id, source_kind, source_ref);

ALTER TABLE ONLY platform.market_room_score_snapshots
    ADD CONSTRAINT market_room_score_snapshots_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.market_room_teams
    ADD CONSTRAINT market_room_teams_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.market_room_teams
    ADD CONSTRAINT market_room_teams_room_id_key UNIQUE (room_id);

ALTER TABLE ONLY platform.market_rooms
    ADD CONSTRAINT market_rooms_code_key UNIQUE (code);

ALTER TABLE ONLY platform.market_rooms
    ADD CONSTRAINT market_rooms_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.mentor_interactions
    ADD CONSTRAINT mentor_interactions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.mfa_recovery_codes
    ADD CONSTRAINT mfa_recovery_codes_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.order_book_orders
    ADD CONSTRAINT order_book_orders_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.order_book_trades
    ADD CONSTRAINT order_book_trades_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.platform_admin_flags
    ADD CONSTRAINT platform_admin_flags_pkey PRIMARY KEY (key);

ALTER TABLE ONLY platform.platform_challenge_entries
    ADD CONSTRAINT platform_challenge_entries_pkey PRIMARY KEY (challenge_id, user_id);

ALTER TABLE ONLY platform.platform_challenges
    ADD CONSTRAINT platform_challenges_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.platform_news_items
    ADD CONSTRAINT platform_news_items_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.portfolio_cash_entries
    ADD CONSTRAINT portfolio_cash_entries_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.portfolio_positions
    ADD CONSTRAINT portfolio_positions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.portfolio_valuation_snapshots
    ADD CONSTRAINT portfolio_valuation_snapshots_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.story_comments
    ADD CONSTRAINT story_comments_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.story_likes
    ADD CONSTRAINT story_likes_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.story_likes
    ADD CONSTRAINT story_likes_user_id_story_slug_key UNIQUE (user_id, story_slug);

ALTER TABLE ONLY platform.story_progress
    ADD CONSTRAINT story_progress_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.trading_executions
    ADD CONSTRAINT trading_executions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.trading_orders
    ADD CONSTRAINT trading_orders_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.trading_portfolios
    ADD CONSTRAINT trading_portfolios_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.user_preferences
    ADD CONSTRAINT user_preferences_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);

ALTER TABLE ONLY platform.watchlist_items
    ADD CONSTRAINT watchlist_items_pkey PRIMARY KEY (id);

CREATE INDEX actuarial_reserving_runs_user_id_created_at_idx ON platform.actuarial_reserving_runs USING btree (user_id, created_at);

CREATE UNIQUE INDEX actuarial_scenarios_user_id_name_key ON platform.actuarial_scenarios USING btree (user_id, name);

CREATE INDEX actuarial_scenarios_user_id_updated_at_idx ON platform.actuarial_scenarios USING btree (user_id, updated_at);

CREATE INDEX actuarial_simulation_runs_user_id_created_at_idx ON platform.actuarial_simulation_runs USING btree (user_id, created_at);

CREATE INDEX audit_events_actor_user_id_created_at_idx ON platform.audit_events USING btree (actor_user_id, created_at);

CREATE INDEX audit_events_event_type_created_at_idx ON platform.audit_events USING btree (event_type, created_at);

CREATE INDEX audit_events_subject_user_id_created_at_idx ON platform.audit_events USING btree (subject_user_id, created_at);

CREATE INDEX auth_sessions_expires_at_idx ON platform.auth_sessions USING btree (expires_at);

CREATE INDEX auth_sessions_user_id_revoked_at_idx ON platform.auth_sessions USING btree (user_id, revoked_at);

CREATE INDEX auth_tokens_expires_at_idx ON platform.auth_tokens USING btree (expires_at);

CREATE INDEX auth_tokens_session_id_type_idx ON platform.auth_tokens USING btree (session_id, type);

CREATE UNIQUE INDEX auth_tokens_token_hash_key ON platform.auth_tokens USING btree (token_hash);

CREATE INDEX auth_tokens_user_id_type_idx ON platform.auth_tokens USING btree (user_id, type);

CREATE UNIQUE INDEX competency_observations_session_id_competency_key ON platform.competency_observations USING btree (session_id, competency);

CREATE INDEX competency_observations_user_id_competency_created_at_idx ON platform.competency_observations USING btree (user_id, competency, created_at);

CREATE UNIQUE INDEX echo_alerts_active_uq ON platform.echo_alerts USING btree (user_id, fingerprint) WHERE ((status)::text = 'ACTIVE'::text);

CREATE INDEX echo_alerts_user_idx ON platform.echo_alerts USING btree (user_id, created_at DESC);

CREATE INDEX echo_conversations_user_idx ON platform.echo_conversations USING btree (user_id, updated_at DESC);

CREATE INDEX echo_decisions_user_idx ON platform.echo_decisions USING btree (user_id, created_at DESC);

CREATE INDEX echo_messages_conversation_idx ON platform.echo_messages USING btree (conversation_id, created_at);

CREATE UNIQUE INDEX learning_assessments_session_id_key ON platform.learning_assessments USING btree (session_id);

CREATE INDEX learning_assessments_user_id_mission_slug_idx ON platform.learning_assessments USING btree (user_id, mission_slug);

CREATE UNIQUE INDEX learning_commands_session_id_idempotency_key_key ON platform.learning_commands USING btree (session_id, idempotency_key);

CREATE UNIQUE INDEX learning_commands_session_id_seq_key ON platform.learning_commands USING btree (session_id, seq);

CREATE UNIQUE INDEX learning_events_session_id_ordinal_key ON platform.learning_events USING btree (session_id, ordinal);

CREATE INDEX learning_events_session_id_type_idx ON platform.learning_events USING btree (session_id, type);

CREATE INDEX learning_sessions_parent_session_id_idx ON platform.learning_sessions USING btree (parent_session_id);

CREATE INDEX learning_sessions_user_id_mission_slug_idx ON platform.learning_sessions USING btree (user_id, mission_slug);

CREATE INDEX learning_sessions_user_id_status_idx ON platform.learning_sessions USING btree (user_id, status);

CREATE INDEX market_room_decisions_room_idx ON platform.market_room_decisions USING btree (room_id, created_at DESC);

CREATE INDEX market_room_events_room_seq_idx ON platform.market_room_events USING btree (room_id, seq);

CREATE INDEX market_room_ledger_member_idx ON platform.market_room_ledger USING btree (member_id, created_at DESC);

CREATE INDEX market_room_members_room_idx ON platform.market_room_members USING btree (room_id) WHERE (left_at IS NULL);

CREATE INDEX market_room_members_user_idx ON platform.market_room_members USING btree (user_id) WHERE (left_at IS NULL);

CREATE INDEX market_room_messages_room_idx ON platform.market_room_messages USING btree (room_id, created_at DESC);

CREATE INDEX market_room_score_snapshots_room_idx ON platform.market_room_score_snapshots USING btree (room_id, created_at DESC);

CREATE INDEX market_rooms_host_idx ON platform.market_rooms USING btree (host_user_id);

CREATE INDEX market_rooms_status_idx ON platform.market_rooms USING btree (status, visibility, created_at DESC);

CREATE INDEX mentor_interactions_session_id_created_at_idx ON platform.mentor_interactions USING btree (session_id, created_at);

CREATE INDEX mfa_recovery_codes_user_id_used_at_idx ON platform.mfa_recovery_codes USING btree (user_id, used_at);

CREATE INDEX order_book_orders_book_idx ON platform.order_book_orders USING btree (symbol, side, limit_price_millimes, created_at);

CREATE INDEX order_book_orders_user_idx ON platform.order_book_orders USING btree (user_id, created_at DESC);

CREATE INDEX order_book_trades_symbol_idx ON platform.order_book_trades USING btree (symbol, executed_at DESC);

CREATE UNIQUE INDEX portfolio_cash_entries_execution_id_key ON platform.portfolio_cash_entries USING btree (execution_id);

CREATE INDEX portfolio_cash_entries_portfolio_id_occurred_at_idx ON platform.portfolio_cash_entries USING btree (portfolio_id, occurred_at);

CREATE UNIQUE INDEX portfolio_cash_entries_portfolio_id_sequence_key ON platform.portfolio_cash_entries USING btree (portfolio_id, sequence);

CREATE UNIQUE INDEX portfolio_positions_portfolio_id_instrument_id_key ON platform.portfolio_positions USING btree (portfolio_id, instrument_id);

CREATE INDEX portfolio_valuation_snapshots_portfolio_id_as_of_idx ON platform.portfolio_valuation_snapshots USING btree (portfolio_id, as_of);

CREATE INDEX story_comments_story_visible_idx ON platform.story_comments USING btree (story_slug, status, created_at DESC);

CREATE INDEX story_likes_story_slug_idx ON platform.story_likes USING btree (story_slug);

CREATE UNIQUE INDEX story_progress_user_id_story_slug_key ON platform.story_progress USING btree (user_id, story_slug);

CREATE INDEX trading_executions_order_id_idx ON platform.trading_executions USING btree (order_id);

CREATE INDEX trading_executions_portfolio_id_executed_at_idx ON platform.trading_executions USING btree (portfolio_id, executed_at);

CREATE UNIQUE INDEX trading_executions_portfolio_id_sequence_key ON platform.trading_executions USING btree (portfolio_id, sequence);

CREATE UNIQUE INDEX trading_orders_portfolio_id_client_order_id_key ON platform.trading_orders USING btree (portfolio_id, client_order_id);

CREATE UNIQUE INDEX trading_orders_portfolio_id_sequence_key ON platform.trading_orders USING btree (portfolio_id, sequence);

CREATE INDEX trading_orders_portfolio_id_status_idx ON platform.trading_orders USING btree (portfolio_id, status);

CREATE INDEX trading_orders_portfolio_id_submitted_at_idx ON platform.trading_orders USING btree (portfolio_id, submitted_at);

CREATE UNIQUE INDEX trading_portfolios_user_id_name_key ON platform.trading_portfolios USING btree (user_id, name);

CREATE INDEX trading_portfolios_user_id_status_idx ON platform.trading_portfolios USING btree (user_id, status);

CREATE UNIQUE INDEX user_preferences_user_id_key ON platform.user_preferences USING btree (user_id);

CREATE INDEX users_created_at_idx ON platform.users USING btree (created_at);

CREATE UNIQUE INDEX users_email_key ON platform.users USING btree (email);

CREATE INDEX users_role_idx ON platform.users USING btree (role);

CREATE INDEX users_status_idx ON platform.users USING btree (status);

CREATE UNIQUE INDEX watchlist_items_user_id_instrument_id_key ON platform.watchlist_items USING btree (user_id, instrument_id);

ALTER TABLE ONLY platform.actuarial_reserving_runs
    ADD CONSTRAINT actuarial_reserving_runs_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.actuarial_scenarios
    ADD CONSTRAINT actuarial_scenarios_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.actuarial_simulation_runs
    ADD CONSTRAINT actuarial_simulation_runs_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.audit_events
    ADD CONSTRAINT audit_events_actor_user_id_fkey FOREIGN KEY (actor_user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE SET NULL;

ALTER TABLE ONLY platform.audit_events
    ADD CONSTRAINT audit_events_subject_user_id_fkey FOREIGN KEY (subject_user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE SET NULL;

ALTER TABLE ONLY platform.auth_sessions
    ADD CONSTRAINT auth_sessions_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.auth_tokens
    ADD CONSTRAINT auth_tokens_replaced_by_id_fkey FOREIGN KEY (replaced_by_id) REFERENCES platform.auth_tokens(id) ON UPDATE CASCADE ON DELETE SET NULL;

ALTER TABLE ONLY platform.auth_tokens
    ADD CONSTRAINT auth_tokens_session_id_fkey FOREIGN KEY (session_id) REFERENCES platform.auth_sessions(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.auth_tokens
    ADD CONSTRAINT auth_tokens_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.competency_observations
    ADD CONSTRAINT competency_observations_session_id_fkey FOREIGN KEY (session_id) REFERENCES platform.learning_sessions(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.competency_observations
    ADD CONSTRAINT competency_observations_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.echo_alerts
    ADD CONSTRAINT echo_alerts_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.echo_conversations
    ADD CONSTRAINT echo_conversations_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.echo_decisions
    ADD CONSTRAINT echo_decisions_portfolio_id_fkey FOREIGN KEY (portfolio_id) REFERENCES platform.trading_portfolios(id) ON DELETE SET NULL;

ALTER TABLE ONLY platform.echo_decisions
    ADD CONSTRAINT echo_decisions_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.echo_messages
    ADD CONSTRAINT echo_messages_conversation_id_fkey FOREIGN KEY (conversation_id) REFERENCES platform.echo_conversations(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.echo_messages
    ADD CONSTRAINT echo_messages_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.echo_preferences
    ADD CONSTRAINT echo_preferences_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.learning_assessments
    ADD CONSTRAINT learning_assessments_session_id_fkey FOREIGN KEY (session_id) REFERENCES platform.learning_sessions(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.learning_commands
    ADD CONSTRAINT learning_commands_session_id_fkey FOREIGN KEY (session_id) REFERENCES platform.learning_sessions(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.learning_events
    ADD CONSTRAINT learning_events_session_id_fkey FOREIGN KEY (session_id) REFERENCES platform.learning_sessions(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.learning_sessions
    ADD CONSTRAINT learning_sessions_parent_session_id_fkey FOREIGN KEY (parent_session_id) REFERENCES platform.learning_sessions(id) ON UPDATE CASCADE ON DELETE SET NULL;

ALTER TABLE ONLY platform.learning_sessions
    ADD CONSTRAINT learning_sessions_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_decision_votes
    ADD CONSTRAINT market_room_decision_votes_decision_id_fkey FOREIGN KEY (decision_id) REFERENCES platform.market_room_decisions(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_decision_votes
    ADD CONSTRAINT market_room_decision_votes_member_id_fkey FOREIGN KEY (member_id) REFERENCES platform.market_room_members(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_decisions
    ADD CONSTRAINT market_room_decisions_proposer_member_id_fkey FOREIGN KEY (proposer_member_id) REFERENCES platform.market_room_members(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_decisions
    ADD CONSTRAINT market_room_decisions_room_id_fkey FOREIGN KEY (room_id) REFERENCES platform.market_rooms(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_decisions
    ADD CONSTRAINT market_room_decisions_team_id_fkey FOREIGN KEY (team_id) REFERENCES platform.market_room_teams(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_events
    ADD CONSTRAINT market_room_events_actor_user_id_fkey FOREIGN KEY (actor_user_id) REFERENCES platform.users(id);

ALTER TABLE ONLY platform.market_room_events
    ADD CONSTRAINT market_room_events_room_id_fkey FOREIGN KEY (room_id) REFERENCES platform.market_rooms(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_ledger
    ADD CONSTRAINT market_room_ledger_member_id_fkey FOREIGN KEY (member_id) REFERENCES platform.market_room_members(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_ledger
    ADD CONSTRAINT market_room_ledger_room_id_fkey FOREIGN KEY (room_id) REFERENCES platform.market_rooms(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_members
    ADD CONSTRAINT market_room_members_portfolio_id_fkey FOREIGN KEY (portfolio_id) REFERENCES platform.trading_portfolios(id);

ALTER TABLE ONLY platform.market_room_members
    ADD CONSTRAINT market_room_members_room_id_fkey FOREIGN KEY (room_id) REFERENCES platform.market_rooms(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_members
    ADD CONSTRAINT market_room_members_team_id_fkey FOREIGN KEY (team_id) REFERENCES platform.market_room_teams(id) ON DELETE SET NULL;

ALTER TABLE ONLY platform.market_room_members
    ADD CONSTRAINT market_room_members_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id);

ALTER TABLE ONLY platform.market_room_messages
    ADD CONSTRAINT market_room_messages_room_id_fkey FOREIGN KEY (room_id) REFERENCES platform.market_rooms(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_messages
    ADD CONSTRAINT market_room_messages_sender_user_id_fkey FOREIGN KEY (sender_user_id) REFERENCES platform.users(id);

ALTER TABLE ONLY platform.market_room_rewards
    ADD CONSTRAINT market_room_rewards_member_id_fkey FOREIGN KEY (member_id) REFERENCES platform.market_room_members(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_rewards
    ADD CONSTRAINT market_room_rewards_room_id_fkey FOREIGN KEY (room_id) REFERENCES platform.market_rooms(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_score_snapshots
    ADD CONSTRAINT market_room_score_snapshots_member_id_fkey FOREIGN KEY (member_id) REFERENCES platform.market_room_members(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_score_snapshots
    ADD CONSTRAINT market_room_score_snapshots_room_id_fkey FOREIGN KEY (room_id) REFERENCES platform.market_rooms(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_room_teams
    ADD CONSTRAINT market_room_teams_portfolio_id_fkey FOREIGN KEY (portfolio_id) REFERENCES platform.trading_portfolios(id);

ALTER TABLE ONLY platform.market_room_teams
    ADD CONSTRAINT market_room_teams_room_id_fkey FOREIGN KEY (room_id) REFERENCES platform.market_rooms(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.market_rooms
    ADD CONSTRAINT market_rooms_host_user_id_fkey FOREIGN KEY (host_user_id) REFERENCES platform.users(id);

ALTER TABLE ONLY platform.mentor_interactions
    ADD CONSTRAINT mentor_interactions_session_id_fkey FOREIGN KEY (session_id) REFERENCES platform.learning_sessions(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.mentor_interactions
    ADD CONSTRAINT mentor_interactions_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.mfa_recovery_codes
    ADD CONSTRAINT mfa_recovery_codes_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.order_book_orders
    ADD CONSTRAINT order_book_orders_portfolio_id_fkey FOREIGN KEY (portfolio_id) REFERENCES platform.trading_portfolios(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.order_book_orders
    ADD CONSTRAINT order_book_orders_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.order_book_trades
    ADD CONSTRAINT order_book_trades_buy_order_id_fkey FOREIGN KEY (buy_order_id) REFERENCES platform.order_book_orders(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.order_book_trades
    ADD CONSTRAINT order_book_trades_sell_order_id_fkey FOREIGN KEY (sell_order_id) REFERENCES platform.order_book_orders(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.platform_challenge_entries
    ADD CONSTRAINT platform_challenge_entries_challenge_id_fkey FOREIGN KEY (challenge_id) REFERENCES platform.platform_challenges(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.portfolio_cash_entries
    ADD CONSTRAINT portfolio_cash_entries_execution_id_fkey FOREIGN KEY (execution_id) REFERENCES platform.trading_executions(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.portfolio_cash_entries
    ADD CONSTRAINT portfolio_cash_entries_portfolio_id_fkey FOREIGN KEY (portfolio_id) REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.portfolio_positions
    ADD CONSTRAINT portfolio_positions_instrument_id_fkey FOREIGN KEY (instrument_id) REFERENCES market.instruments(id) ON UPDATE CASCADE ON DELETE RESTRICT;

ALTER TABLE ONLY platform.portfolio_positions
    ADD CONSTRAINT portfolio_positions_portfolio_id_fkey FOREIGN KEY (portfolio_id) REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.portfolio_valuation_snapshots
    ADD CONSTRAINT portfolio_valuation_snapshots_portfolio_id_fkey FOREIGN KEY (portfolio_id) REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.story_comments
    ADD CONSTRAINT story_comments_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.story_likes
    ADD CONSTRAINT story_likes_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON DELETE CASCADE;

ALTER TABLE ONLY platform.story_progress
    ADD CONSTRAINT story_progress_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.trading_executions
    ADD CONSTRAINT trading_executions_instrument_id_fkey FOREIGN KEY (instrument_id) REFERENCES market.instruments(id) ON UPDATE CASCADE ON DELETE RESTRICT;

ALTER TABLE ONLY platform.trading_executions
    ADD CONSTRAINT trading_executions_order_id_fkey FOREIGN KEY (order_id) REFERENCES platform.trading_orders(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.trading_executions
    ADD CONSTRAINT trading_executions_portfolio_id_fkey FOREIGN KEY (portfolio_id) REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.trading_orders
    ADD CONSTRAINT trading_orders_instrument_id_fkey FOREIGN KEY (instrument_id) REFERENCES market.instruments(id) ON UPDATE CASCADE ON DELETE RESTRICT;

ALTER TABLE ONLY platform.trading_orders
    ADD CONSTRAINT trading_orders_portfolio_id_fkey FOREIGN KEY (portfolio_id) REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.trading_portfolios
    ADD CONSTRAINT trading_portfolios_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.user_preferences
    ADD CONSTRAINT user_preferences_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.watchlist_items
    ADD CONSTRAINT watchlist_items_instrument_id_fkey FOREIGN KEY (instrument_id) REFERENCES market.instruments(id) ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE ONLY platform.watchlist_items
    ADD CONSTRAINT watchlist_items_user_id_fkey FOREIGN KEY (user_id) REFERENCES platform.users(id) ON UPDATE CASCADE ON DELETE CASCADE;

