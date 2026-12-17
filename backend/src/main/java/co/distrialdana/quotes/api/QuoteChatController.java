package co.distrialdana.quotes.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.platform.ApiException;
import co.distrialdana.quotes.application.QuoteChat;
import co.distrialdana.quotes.domain.ChatMessage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * El chat de la cotización (HU-QUO-008, 07-api/contracts/07-quotes.yaml, tag chat). Solo el cliente que la envió y el
 * asesor que la tomó; para los demás no existe.
 */
@RestController
@RequestMapping(QuotesController.BASE + "/{quoteId}/messages")
class QuoteChatController {

	private static final String CUSTOMER = "ROLE_customer";

	private static final int MAX_LIMIT = 100;

	private final QuoteChat chat;

	QuoteChatController(QuoteChat chat) {
		this.chat = chat;
	}

	/** El texto se revisa sin los espacios del inicio y del final. */
	record SendRequest(@NotBlank(message = "Escribe el mensaje.") @Size(max = 2000,
			message = "El mensaje va hasta 2.000 caracteres.") String body,
			@Pattern(regexp = "ask", message = "La única opción rápida que se envía es ask.") String quickAction) {

		SendRequest {
			body = body == null ? null : body.strip();
		}

	}

	record MessageBody(UUID messageId, String senderType, String body, String quickAction, Instant readAt,
			Instant createdAt) {

		static MessageBody of(ChatMessage message) {
			return new MessageBody(message.messageId(), message.sender().code(), message.body(), message.quickAction(),
					message.readAt(), message.createdAt());
		}

	}

	record PageBody(List<MessageBody> items, String nextCursor) {

		PageBody {
			items = List.copyOf(items);
		}

	}

	@GetMapping
	@PreAuthorize("hasAnyRole('customer', 'sales_advisor')")
	PageBody list(Authentication auth, @PathVariable UUID quoteId, @RequestParam(defaultValue = "20") int limit,
			@RequestParam(required = false) String after) {
		if (limit < 1 || limit > MAX_LIMIT) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_paging", "La paginación no es válida",
					"limit va de 1 a 100.");
		}
		QuoteChat.Page page = chat.list(QuotesController.userId(auth), customer(auth), quoteId, limit, after);
		return new PageBody(page.items().stream().map(MessageBody::of).toList(), page.nextCursor());
	}

	@PostMapping
	@PreAuthorize("hasAnyRole('customer', 'sales_advisor')")
	ResponseEntity<MessageBody> send(Authentication auth, @PathVariable UUID quoteId,
			@Valid @RequestBody SendRequest request) {
		ChatMessage message = chat.send(QuotesController.userId(auth), customer(auth), quoteId, request.body(),
				request.quickAction());
		return ResponseEntity.status(HttpStatus.CREATED).body(MessageBody.of(message));
	}

	@PostMapping("/read")
	@PreAuthorize("hasAnyRole('customer', 'sales_advisor')")
	ResponseEntity<Void> read(Authentication auth, @PathVariable UUID quoteId) {
		chat.markRead(QuotesController.userId(auth), customer(auth), quoteId);
		return ResponseEntity.noContent().build();
	}

	private static boolean customer(Authentication auth) {
		return QuotesController.has(auth, CUSTOMER);
	}

}
