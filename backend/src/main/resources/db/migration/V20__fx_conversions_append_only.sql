-- The exchange advice is a record of money, as the cash entries and the bank's statement are: append-only too.
-- An error is corrected by a conversion the other way, never by rewriting or removing the advice.
CREATE TRIGGER fx_conversions_append_only BEFORE UPDATE OR DELETE ON platform.fx_conversions
    FOR EACH ROW EXECUTE FUNCTION bank.append_only();
CREATE TRIGGER fx_conversions_no_truncate BEFORE TRUNCATE ON platform.fx_conversions
    FOR EACH STATEMENT EXECUTE FUNCTION bank.append_only();
