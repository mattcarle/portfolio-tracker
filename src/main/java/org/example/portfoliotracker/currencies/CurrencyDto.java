package org.example.portfoliotracker.currencies;

public record CurrencyDto(String code, String name, Short minorUnits) {

    static CurrencyDto from(Currency c) {
        return new CurrencyDto(c.getCode(), c.getName(), c.getMinorUnits());
    }
}
