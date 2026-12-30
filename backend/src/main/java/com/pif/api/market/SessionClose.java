package com.pif.api.market;

import java.time.LocalDate;

/**
 * One real session of a replayed instrument, in the prices the desk quotes today (splits and free shares scaled), in
 * thousandths of its currency. {@code dividend}: gross amount per share detached that session. {@code kappa} and
 * {@code volume}: the latent book of the desk, κ = Y·σ/√V from the 21 sessions before, and V. {@code traded}: false when
 * no share changed hands, so the close is only the previous one carried forward.
 */
public record SessionClose(LocalDate date, double close, double dividend, double kappa, double volume,
    boolean traded) {}
