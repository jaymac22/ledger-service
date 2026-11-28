package ledger.web;

import ledger.domain.TransferCommand;
import ledger.service.TransferService;
import ledger.service.TransferService.TransferDetails;
import ledger.service.TransferService.TransferResult;
import ledger.web.Dtos.TransferRequest;
import ledger.web.Dtos.TransferResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/transfers")
@Tag(name = "Transfers")
public class TransferController {

    private final TransferService transfers;

    public TransferController(TransferService transfers) {
        this.transfers = transfers;
    }

    @PostMapping
    @Operation(summary = "Move money between two accounts",
            description = "201 = completed, 200 = idempotent replay, 422 = rejected (e.g. insufficient funds), "
                    + "409 = Idempotency-Key reused with a different body")
    public ResponseEntity<TransferResponse> create(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                                   @Valid @RequestBody TransferRequest request) {
        TransferCommand command = new TransferCommand(request.sourceAccountId(), request.destinationAccountId(),
                request.amount(), request.currency(), request.description());
        TransferResult result = transfers.transfer(idempotencyKey, command);
        return respond(result, transfers.get(result.transfer().getId()));
    }

    @GetMapping("/{id}")
    public TransferResponse get(@PathVariable UUID id) {
        TransferDetails details = transfers.get(id);
        return TransferResponse.of(details.transfer(), details.entries());
    }

    @GetMapping
    @Operation(summary = "Recent transfers, optionally filtered by account")
    public List<TransferResponse> recent(@RequestParam(required = false) UUID accountId,
                                         @RequestParam(defaultValue = "50") int limit) {
        return transfers.recent(accountId, limit).stream()
                .map(t -> TransferResponse.of(t, List.of()))
                .toList();
    }

    static ResponseEntity<TransferResponse> respond(TransferResult result, TransferDetails details) {
        return ResponseEntity.status(AccountController.statusFor(result.replayed(), details.completed()))
                .header("Idempotent-Replayed", Boolean.toString(result.replayed()))
                .body(TransferResponse.of(details.transfer(), details.entries()));
    }
}
