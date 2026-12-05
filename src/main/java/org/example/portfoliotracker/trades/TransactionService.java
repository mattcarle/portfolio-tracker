package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.portfolios.PortfolioService;
import org.example.portfoliotracker.securities.Security;
import org.example.portfoliotracker.securities.SecurityRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class TransactionService {

    private final PortfolioService portfolios;
    private final TransactionRepository transactions;
    private final SecurityRepository securities;

    public TransactionService(PortfolioService portfolios, TransactionRepository transactions,
                              SecurityRepository securities) {
        this.portfolios = portfolios;
        this.transactions = transactions;
        this.securities = securities;
    }

    /**
     * The 500 most recent transactions of one of the user's portfolios in a currency, newest first (404 if the
     * portfolio is not the user's). Without a currency, the one of the portfolio's latest transaction is used.
     */
    public TransactionListDto list(String username, long portfolioId, String currency) {
        portfolios.get(username, portfolioId);
        List<String> currencies = transactions.findCurrencies(portfolioId).stream().map(String::trim).toList();
        String selected = currency == null || currency.isBlank() ? (currencies.isEmpty() ? null : currencies.get(0))
                : currency.trim().toUpperCase(Locale.ROOT);
        if (selected == null) {
            return new TransactionListDto(null, currencies, List.of());
        }

        List<PortfolioTransaction> rows =
                transactions.findTop500ByPortfolioIdAndCurrencyOrderByDateDescIdDesc(portfolioId, selected);
        Set<Long> securityIds = rows.stream().map(PortfolioTransaction::getSecurityId)
                .filter(id -> id != null).collect(Collectors.toSet());
        Map<Long, Security> byId = securities.findAllById(securityIds).stream()
                .collect(Collectors.toMap(Security::getId, Function.identity()));
        return new TransactionListDto(selected, currencies,
                rows.stream().map(t -> TransactionDto.from(t, byId.get(t.getSecurityId()))).toList());
    }
}
