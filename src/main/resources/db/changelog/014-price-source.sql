-- Where a price came from: Yahoo Finance first, FT.com for dates Yahoo has no price for. All earlier prices are Yahoo's.
ALTER TABLE price ADD COLUMN source VARCHAR(10) NOT NULL DEFAULT 'YAHOO';
ALTER TABLE price ADD CONSTRAINT ck_price_source CHECK (source IN ('YAHOO', 'FT'));
