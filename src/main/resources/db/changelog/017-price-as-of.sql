-- The time a price is as of, when the source gave one (a price taken while the market was open).
ALTER TABLE price ADD COLUMN as_of TIMESTAMP WITH TIME ZONE;
