package com.shiftmanager.notification;

import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.notification.NotificationService.NotificationResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Siempre opera sobre las notificaciones del usuario autenticado en su empresa activa. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService service;
    private final CurrentUserProvider currentUser;

    public NotificationController(NotificationService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<NotificationResponse> latest() {
        return service.latest(currentUser.get());
    }

    /** Preferencia de avisos por correo del usuario (vale para todas sus empresas). */
    @GetMapping("/preferences")
    public NotificationService.Preferences preferences() {
        return service.preferences(currentUser.get());
    }

    public record PreferencesRequest(boolean emailNotifications) {}

    @PutMapping("/preferences")
    public NotificationService.Preferences updatePreferences(@RequestBody PreferencesRequest req) {
        return service.updatePreferences(currentUser.get(), req.emailNotifications());
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount() {
        return Map.of("count", service.unreadCount(currentUser.get()));
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@PathVariable Long id) {
        service.markRead(currentUser.get(), id);
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllRead() {
        service.markAllRead(currentUser.get());
    }
}
