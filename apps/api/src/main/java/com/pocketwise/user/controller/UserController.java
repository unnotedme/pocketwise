package com.pocketwise.user.controller;

import com.pocketwise.auth.controller.SessionResponses;
import com.pocketwise.auth.dto.AuthResponse;
import com.pocketwise.auth.service.AccountService;
import com.pocketwise.common.web.ClientInfo;
import com.pocketwise.security.CurrentUser;
import com.pocketwise.user.dto.ChangePasswordRequest;
import com.pocketwise.user.dto.ConsentRequest;
import com.pocketwise.user.dto.ConsentResponse;
import com.pocketwise.user.dto.DeleteAccountRequest;
import com.pocketwise.user.export.DataExportService;
import com.pocketwise.user.dto.UpdateProfileRequest;
import com.pocketwise.user.dto.UserResponse;
import com.pocketwise.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me")
@Tag(name = "Users")
public class UserController {

    private final UserService userService;
    private final AccountService accountService;
    private final SessionResponses sessionResponses;
    private final DataExportService dataExport;

    public UserController(UserService userService, AccountService accountService, SessionResponses sessionResponses,
            DataExportService dataExport) {
        this.dataExport = dataExport;
        this.userService = userService;
        this.accountService = accountService;
        this.sessionResponses = sessionResponses;
    }

    @GetMapping
    @Operation(summary = "Get the signed-in user's profile")
    public UserResponse me() {
        return UserResponse.from(userService.requireActive(CurrentUser.id()));
    }

    @PatchMapping
    @Operation(summary = "Update profile and preferences")
    public UserResponse update(@Valid @RequestBody UpdateProfileRequest body, HttpServletRequest request) {
        return UserResponse.from(userService.updateProfile(CurrentUser.id(), body, ClientInfo.ip(request)));
    }

    @PostMapping("/onboarding/complete")
    @Operation(summary = "Mark onboarding as complete")
    public UserResponse completeOnboarding() {
        return UserResponse.from(userService.completeOnboarding(CurrentUser.id()));
    }

    @PutMapping("/password")
    @Operation(summary = "Change password; signs out other sessions and returns a new session")
    public ResponseEntity<AuthResponse> changePassword(@Valid @RequestBody ChangePasswordRequest body,
            HttpServletRequest request) {
        return sessionResponses.respond(HttpStatus.OK, accountService.changePassword(CurrentUser.id(),
                body.currentPassword(), body.newPassword(), ClientInfo.userAgent(request), ClientInfo.ip(request)), request);
    }

    @DeleteMapping
    @Operation(summary = "Delete the account (password, or DELETE for accounts without one)")
    public ResponseEntity<Void> delete(@Valid @RequestBody DeleteAccountRequest body, HttpServletRequest request) {
        accountService.deleteAccount(CurrentUser.id(), body.password(), body.confirmation(), ClientInfo.ip(request));
        return ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/export", produces = "application/json")
    @Operation(summary = "Download everything Pocketwise holds about you, as JSON")
    public ResponseEntity<String> export(HttpServletRequest request) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"pocketwise-export.json\"")
                .header("Cache-Control", "no-store")
                .body(dataExport.export(CurrentUser.id(), ClientInfo.ip(request)));
    }

    @GetMapping("/consents")
    @Operation(summary = "Current consent state")
    public List<ConsentResponse> consents() {
        return userService.currentConsents(CurrentUser.id());
    }

    @PostMapping("/consents")
    @Operation(summary = "Record a consent decision")
    public List<ConsentResponse> recordConsent(@Valid @RequestBody ConsentRequest body, HttpServletRequest request) {
        return userService.recordConsent(CurrentUser.id(), body, ClientInfo.ip(request));
    }
}
