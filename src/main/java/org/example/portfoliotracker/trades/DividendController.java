package org.example.portfoliotracker.trades;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dividends")
@Tag(name = "Dividends")
public class DividendController {

    private final DividendService dividends;

    public DividendController(DividendService dividends) {
        this.dividends = dividends;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a dividend",
            description = "Records a DIVIDEND transaction on a security and adds its (positive) amount to the "
                    + "portfolio's cash balance, in the security's currency, from the dividend date onwards. The date "
                    + "may be in the past. The holding is not changed. 404 if the portfolio is not yours.")
    public DividendDto create(Authentication auth, @Valid @RequestBody DividendRequest request) {
        return dividends.create(auth.getName(), request);
    }
}
