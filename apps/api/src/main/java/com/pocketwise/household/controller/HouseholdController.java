package com.pocketwise.household.controller;

import com.pocketwise.common.web.ClientInfo;
import com.pocketwise.household.dto.HouseholdDtos.HouseholdNameRequest;
import com.pocketwise.household.dto.HouseholdDtos.InviteRequest;
import com.pocketwise.household.dto.HouseholdDtos.MyHouseholdResponse;
import com.pocketwise.household.dto.HouseholdDtos.RoleRequest;
import com.pocketwise.household.dto.HouseholdSummaryDtos.ContributionRequest;
import com.pocketwise.household.dto.HouseholdSummaryDtos.ContributionResponse;
import com.pocketwise.household.dto.HouseholdSummaryDtos.HouseholdSummaryResponse;
import com.pocketwise.household.service.HouseholdService;
import com.pocketwise.household.service.HouseholdSummaryService;
import com.pocketwise.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Every operation acts on the caller's own household; a household id is never taken from the client. */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Household")
public class HouseholdController {

    private final HouseholdService service;
    private final HouseholdSummaryService summary;

    private final com.pocketwise.household.settleup.SettleUpService settleUp;

    public HouseholdController(HouseholdService service, HouseholdSummaryService summary,
            com.pocketwise.household.settleup.SettleUpService settleUp) {
        this.settleUp = settleUp;
        this.service = service;
        this.summary = summary;
    }

    @GetMapping("/household/summary")
    @Operation(summary = "Combined household view: shared spending, shared bills, household budgets and goals")
    public HouseholdSummaryResponse summary() {
        return summary.summary(CurrentUser.id());
    }

    @PostMapping("/household/contributions")
    @Operation(summary = "Suggest monthly contributions (equal, income-based, percentages or fixed), with the arithmetic")
    public ContributionResponse contributions(@Valid @RequestBody ContributionRequest body) {
        return summary.contributions(CurrentUser.id(), body);
    }

    @GetMapping("/household/settle-up")
    @Operation(summary = "Who owes whom for shared spending, and suggested payments to settle up")
    public com.pocketwise.household.settleup.SettleUpDtos.SettleUpResponse settleUp() {
        return settleUp.settleUp(CurrentUser.id());
    }

    @PostMapping("/household/settlements")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record a settle-up payment between two members")
    public com.pocketwise.household.settleup.SettleUpDtos.SettlementResponse recordSettlement(
            @Valid @RequestBody com.pocketwise.household.settleup.SettleUpDtos.SettlementRequest body,
            HttpServletRequest request) {
        return settleUp.record(CurrentUser.id(), body, ClientInfo.ip(request));
    }

    @DeleteMapping("/household/settlements/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a recorded settle-up payment")
    public void deleteSettlement(@PathVariable UUID id, HttpServletRequest request) {
        settleUp.delete(CurrentUser.id(), id, ClientInfo.ip(request));
    }

    @GetMapping("/household")
    @Operation(summary = "My household (null if none) and invitations I've received")
    public MyHouseholdResponse mine() {
        return service.mine(CurrentUser.id());
    }

    @PostMapping("/household")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a household (you become its owner; needs a verified email)")
    public MyHouseholdResponse create(@Valid @RequestBody HouseholdNameRequest body, HttpServletRequest request) {
        return service.create(CurrentUser.id(), body.name(), ClientInfo.ip(request));
    }

    @PatchMapping("/household")
    @Operation(summary = "Rename the household (owner)")
    public MyHouseholdResponse rename(@Valid @RequestBody HouseholdNameRequest body, HttpServletRequest request) {
        return service.rename(CurrentUser.id(), body.name(), ClientInfo.ip(request));
    }

    @DeleteMapping("/household")
    @Operation(summary = "End the household for everyone (owner). Shared records return to their owners.")
    public MyHouseholdResponse dissolve(HttpServletRequest request) {
        return service.dissolve(CurrentUser.id(), ClientInfo.ip(request));
    }

    @PostMapping("/household/leave")
    @Operation(summary = "Leave the household. Your shared records become private to you again.")
    public MyHouseholdResponse leave(HttpServletRequest request) {
        return service.leave(CurrentUser.id(), ClientInfo.ip(request));
    }

    @PostMapping("/household/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Invite someone by email (owner; expires in 14 days)")
    public MyHouseholdResponse invite(@Valid @RequestBody InviteRequest body, HttpServletRequest request) {
        return service.invite(CurrentUser.id(), body.email(), ClientInfo.ip(request));
    }

    @DeleteMapping("/household/invitations/{id}")
    @Operation(summary = "Withdraw a pending invitation (owner)")
    public MyHouseholdResponse revoke(@PathVariable UUID id, HttpServletRequest request) {
        return service.revokeInvitation(CurrentUser.id(), id, ClientInfo.ip(request));
    }

    @PostMapping("/household-invitations/{id}/accept")
    @Operation(summary = "Accept an invitation sent to your verified email")
    public MyHouseholdResponse accept(@PathVariable UUID id, HttpServletRequest request) {
        return service.accept(CurrentUser.id(), id, ClientInfo.ip(request));
    }

    @PostMapping("/household-invitations/{id}/decline")
    @Operation(summary = "Decline an invitation")
    public MyHouseholdResponse decline(@PathVariable UUID id, HttpServletRequest request) {
        return service.decline(CurrentUser.id(), id, ClientInfo.ip(request));
    }

    @DeleteMapping("/household/members/{userId}")
    @Operation(summary = "Remove a member (owner). Their shared records become private to them.")
    public MyHouseholdResponse remove(@PathVariable UUID userId, HttpServletRequest request) {
        return service.removeMember(CurrentUser.id(), userId, ClientInfo.ip(request));
    }

    @PutMapping("/household/members/{userId}/role")
    @Operation(summary = "Change a member's role (owner)")
    public MyHouseholdResponse role(@PathVariable UUID userId, @Valid @RequestBody RoleRequest body,
            HttpServletRequest request) {
        return service.setRole(CurrentUser.id(), userId, body.role(), ClientInfo.ip(request));
    }
}
