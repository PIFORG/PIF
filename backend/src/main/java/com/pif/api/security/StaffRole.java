package com.pif.api.security;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who may do what behind the scenes. Three staff roles, separated as the jobs are in a real trading-room simulator
 * and on a real exchange (see docs/RAPPORT.md, Administration):
 *
 * <ul>
 *   <li>{@code ADMIN}, the platform administrator: accounts and roles, the instrument reference data, the AI models;
 *       also everything the game master does, so that a platform with a single staff member still works;</li>
 *   <li>{@code GAME_MASTER}, the facilitator (the instructor of a classroom simulator): opens and closes markets,
 *       publishes or withdraws news, turns missions, scenarios and challenges on or off, reads players' performance
 *       under pseudonyms; never sees an email nor an account;</li>
 *   <li>{@code AUDITOR}: reads the audit log, the job journal, the alerts and the bank reconciliation, and changes
 *       nothing: whoever checks is not whoever acts (separation of duties, NIST SP 800-53 AC-5).</li>
 * </ul>
 *
 * Checked on the server for every route; the screens only hide what the role cannot use.
 */
public final class StaffRole {

  private StaffRole() {}

  public static final String ADMIN = "ADMIN";
  public static final String GAME_MASTER = "GAME_MASTER";
  public static final String AUDITOR = "AUDITOR";
  public static final List<String> STAFF = List.of(ADMIN, GAME_MASTER, AUDITOR);

  public enum Permission {
    /** Accounts: list, status, role, identity. */
    MANAGE_ACCOUNTS,
    /** Instrument reference data: suspend or reactivate a line. */
    MANAGE_REFERENCE_DATA,
    /** AI models: turn a model on or off. */
    MANAGE_MODELS,
    /** Run the game: market sessions, simulation parameters, news, missions, stress scenarios, challenges. */
    RUN_GAME,
    /** Read the game's state: catalogues, settings, session history. */
    VIEW_GAME,
    /** Players' performance, under pseudonyms, and its export. */
    VIEW_PLAYERS,
    /** Job journal, data freshness, alerts, bank reconciliation. */
    VIEW_OPERATIONS,
    /** The audit log. */
    VIEW_AUDIT
  }

  private static final Map<String, Set<Permission>> GRANTS = Map.of(
      ADMIN, EnumSet.allOf(Permission.class),
      GAME_MASTER, EnumSet.of(Permission.RUN_GAME, Permission.VIEW_GAME, Permission.VIEW_PLAYERS),
      AUDITOR, EnumSet.of(Permission.VIEW_GAME, Permission.VIEW_OPERATIONS, Permission.VIEW_AUDIT));

  public static boolean isStaff(String role) {
    return role != null && GRANTS.containsKey(role);
  }

  public static boolean can(String role, Permission permission) {
    return role != null && GRANTS.getOrDefault(role, Set.of()).contains(permission);
  }

  /** What a role may do, for the screens (they only hide; the server decides). */
  public static List<String> permissions(String role) {
    return GRANTS.getOrDefault(role, Set.of()).stream().map(Enum::name).sorted().toList();
  }
}
