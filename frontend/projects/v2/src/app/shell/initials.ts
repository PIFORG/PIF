/** First letters of the player's names, for the round badge next to the account. */
export function initialsOf(user: { firstName?: string | null; lastName?: string | null } | null | undefined): string {
  return `${user?.firstName?.[0] ?? ''}${user?.lastName?.[0] ?? ''}`.toUpperCase();
}
