-- French transaction tax on the day's net purchase position (BOI-TCA-FIN-10-30 § 137): a sale taking back a
-- purchase of the same session gives back the tax that purchase was charged, as its own cash entry.
ALTER TYPE platform.cash_entry_type ADD VALUE 'TAX_REFUND';
