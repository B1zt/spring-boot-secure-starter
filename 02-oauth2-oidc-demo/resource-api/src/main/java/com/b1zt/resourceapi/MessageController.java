package com.b1zt.resourceapi;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A tiny protected resource. Each endpoint requires a different scope, which is what makes the
 * consent screen's effect visible: a token granted without {@code messages.write} gets a 403 from
 * the POST while the GET keeps working.
 */
@RestController
@RequestMapping("/api/messages")
@Tag(name = "Messages", description = "Scope protected resource")
public class MessageController {

    public record Message(long id, String text, String author, Instant createdAt) {
    }

    public record CreateMessageRequest(@NotBlank @Size(max = 500) String text) {
    }

    private final Map<Long, Message> messages = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    public MessageController() {
        save("Tokens are verified against the provider's public keys, never against a shared secret.", "system");
        save("Try signing in again and unticking messages.write on the consent screen.", "system");
    }

    @GetMapping
    @PreAuthorize("hasAuthority('SCOPE_messages.read')")
    @Operation(summary = "List messages; requires the messages.read scope")
    public List<Message> list() {
        return messages.values().stream()
                .sorted(Comparator.comparingLong(Message::id))
                .toList();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('SCOPE_messages.write')")
    @Operation(summary = "Post a message; requires the messages.write scope")
    public ResponseEntity<Message> create(@AuthenticationPrincipal Jwt jwt,
                                          @Valid @RequestBody CreateMessageRequest request) {
        Message saved = save(request.text(), jwt.getSubject());
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('SCOPE_messages.write') and hasRole('ADMIN')")
    @Operation(summary = "Delete a message; requires the messages.write scope and the ADMIN role")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        return messages.remove(id) == null
                ? ResponseEntity.notFound().build()
                : ResponseEntity.noContent().build();
    }

    private Message save(String text, String author) {
        long id = sequence.incrementAndGet();
        Message message = new Message(id, text, author, Instant.now());
        messages.put(id, message);
        return message;
    }
}
