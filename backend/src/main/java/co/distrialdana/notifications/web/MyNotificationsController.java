package co.distrialdana.notifications.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.distrialdana.notifications.service.NotificationService;
import co.distrialdana.notifications.service.NotificationService.NotificationPage;
import co.distrialdana.platform.ApiException;

/** Mis avisos (contracts/03-notifications.yaml, HU-NOT-001). Cada quien ve solo los suyos. */
@RestController
@RequestMapping("/api/v1/notifications/me/notifications")
class MyNotificationsController {

	private static final int MAX_LIMIT = 100;

	private final NotificationService notifications;

	MyNotificationsController(NotificationService notifications) {
		this.notifications = notifications;
	}

	@GetMapping
	NotificationPage list(Authentication auth, @RequestParam(defaultValue = "false") boolean unreadOnly,
			@RequestParam(defaultValue = "20") int limit, @RequestParam(required = false) String after) {
		if (limit < 1 || limit > MAX_LIMIT) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_paging", "La paginación no es válida",
					"limit va de 1 a 100.");
		}
		return notifications.list(userId(auth), unreadOnly, limit, after);
	}

	@GetMapping("/unread-count")
	UnreadCount unreadCount(Authentication auth) {
		return new UnreadCount(notifications.unreadCount(userId(auth)));
	}

	record UnreadCount(int unread) {
	}

	@PostMapping("/{notificationId}/read")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void markRead(Authentication auth, @PathVariable UUID notificationId) {
		notifications.markRead(userId(auth), notificationId);
	}

	@PostMapping("/read-all")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void markAllRead(Authentication auth) {
		notifications.markAllRead(userId(auth));
	}

	@DeleteMapping("/{notificationId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void dismiss(Authentication auth, @PathVariable UUID notificationId) {
		notifications.dismiss(userId(auth), notificationId);
	}

	@PostMapping("/dismiss-all")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void dismissAll(Authentication auth) {
		notifications.dismissAll(userId(auth));
	}

	private static UUID userId(Authentication auth) {
		return UUID.fromString(auth.getName());
	}

}
