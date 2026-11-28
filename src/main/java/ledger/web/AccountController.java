package ledger.web;

import ledger.service.AccountService;
import ledger.service.TransferService;
import ledger.web.Dtos.AccountResponse;
import ledger.web.Dtos.DepositRequest;
import ledger.web.Dtos.EntryResponse;
import ledger.web.Dtos.OpenAccountRequest;
import ledger.web.Dtos.PageResponse;
import ledger.web.Dtos.TransferResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/accounts")
@Tag(name = "Accounts")
public class AccountController {

    private final AccountService accounts;
    private final TransferService transfers;

    public AccountController(AccountService accounts, TransferService transfers) {
        this.accounts = accounts;
        this.transfers = transfers;
    }

    @PostMapping
    @Operation(summary = "Open a customer account")
    public ResponseEntity<AccountResponse> open(@Valid @RequestBody OpenAccountRequest request) {
        AccountResponse body = AccountResponse.of(accounts.open(request.ownerName(), request.currency()));
        return ResponseEntity.created(ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(body.id()).toUri()).body(body);
    }

    @GetMapping
    @Operation(summary = "List customer accounts")
    public List<AccountResponse> list() {
        return accounts.customerAccounts().stream().map(AccountResponse::of).toList();
    }

    @GetMapping("/{id}")
    public AccountResponse get(@PathVariable UUID id) {
        return AccountResponse.of(accounts.get(id));
    }

    @GetMapping("/{id}/entries")
    @Operation(summary = "Account statement: ledger entries, newest first")
    public PageResponse<EntryResponse> entries(@PathVariable UUID id,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        Page<EntryResponse> result = accounts.statement(id, page, size).map(EntryResponse::of);
        return new PageResponse<>(result.getContent(), result.getNumber(), result.getSize(), result.getTotalElements());
    }

    @PostMapping("/{id}/deposits")
    @Operation(summary = "Deposit external funds (idempotent)")
    public ResponseEntity<TransferResponse> deposit(@PathVariable UUID id,
                                                    @RequestHeader("Idempotency-Key") String idempotencyKey,
                                                    @Valid @RequestBody DepositRequest request) {
        TransferService.TransferResult result = accounts.deposit(id, request.amount(), idempotencyKey);
        TransferService.TransferDetails details = transfers.get(result.transfer().getId());
        return TransferController.respond(result, details);
    }

    static HttpStatus statusFor(boolean replayed, boolean completed) {
        if (!completed) return HttpStatus.UNPROCESSABLE_ENTITY;
        return replayed ? HttpStatus.OK : HttpStatus.CREATED;
    }
}
