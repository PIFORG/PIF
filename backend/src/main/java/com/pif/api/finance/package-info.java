/**
 * PIF financial core: framework-free, deterministic building blocks shared by every service that
 * moves simulated money. Amounts are integer thousandths carried in {@code double}, computed in a
 * fixed operation order so results are deterministic and reproducible. No Spring, persistence or
 * HTTP dependency.
 */
package com.pif.api.finance;
