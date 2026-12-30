/** French words of the game rooms, shared by the lobby and the room. */

export function roomKindLabel(kind: string | null | undefined): string {
  switch (kind) {
    case 'ARCHIVE':
      return 'Archive';
    case 'ARENA':
      return 'Arena';
    case 'FORECAST':
      return 'Forecast';
    case 'DIRECT':
      return 'Direct';
    default:
      return 'Salle';
  }
}

export function roomStatusLabel(status: string | null | undefined): string {
  switch (status) {
    case 'LOBBY':
      return 'Pas encore commencée';
    case 'ACTIVE':
      return 'En cours';
    case 'PAUSED':
      return 'En pause';
    case 'ENDED':
      return 'Terminée';
    default:
      return status ?? '';
  }
}

const DECISION: Record<string, string> = {
  PROPOSED: 'Au vote',
  APPROVED: 'Approuvée',
  REJECTED: 'Rejetée',
  EXECUTED: 'Exécutée',
};

export function decisionLabel(status: string): string {
  return DECISION[status] ?? status;
}

/** What happened in the room, in one line; null for what the page already shows elsewhere (prices, news). */
export function roomEventText(event: Record<string, unknown>): string | null {
  const raw = event['payload'];
  const p = raw && typeof raw === 'object' ? (raw as Record<string, unknown>) : {};
  const who = typeof p['displayName'] === 'string' ? p['displayName'] : 'Un joueur';
  switch (event['type']) {
    case 'ROOM_CREATED':
      return 'Salle ouverte';
    case 'ROOM_STARTED':
      return 'Partie lancée';
    case 'ROOM_PAUSED':
      return 'Partie en pause';
    case 'ROOM_ENDED':
      return 'Partie terminée';
    case 'MEMBER_JOINED':
      return `${who} rejoint la salle`;
    case 'MEMBER_LEFT':
      return `${who} quitte la salle`;
    case 'ORDER_EVENT':
      return p['symbol']
        ? `${who} passe un ordre ${p['side'] === 'SELL' ? 'de vente' : "d'achat"} sur ${String(p['symbol'])}`
        : `${who} passe un ordre`;
    case 'ORDER_CANCELLED':
      return `${who} annule un ordre`;
    case 'POINTS_AWARDED':
      return 'Une mission réussie rapporte des points';
    case 'POINTS_CONVERTED':
      return 'Un joueur convertit des points en capital';
    case 'CREDIT_GRANTED':
      return 'Un joueur obtient un crédit fictif';
    case 'CREDIT_REPAID':
      return 'Un joueur rembourse son crédit';
    case 'DECISION_PROPOSED':
      return 'Une proposition est soumise au comité';
    case 'DECISION_APPROVED':
      return 'Le comité approuve une proposition';
    case 'DECISION_REJECTED':
      return 'Le comité rejette une proposition';
    case 'DECISION_EXECUTED':
      return "L'ordre du comité est transmis";
    case 'CLOCK_ADVANCED':
      return 'Nouvelle séance';
    default:
      return null;
  }
}
