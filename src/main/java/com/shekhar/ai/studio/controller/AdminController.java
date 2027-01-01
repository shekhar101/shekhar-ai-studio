package com.shekhar.ai.studio.controller;

import com.shekhar.ai.studio.dto.AdminWorkspaceActivityDto;
import com.shekhar.ai.studio.dto.ApiResponse;
import com.shekhar.ai.studio.repository.UserRepository;
import com.shekhar.ai.studio.service.GuestWorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final UserRepository userRepository;
    private final GuestWorkspaceService guestWorkspaceService;

    @GetMapping("/workspace-activity")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<AdminWorkspaceActivityDto>> getWorkspaceActivity() {
        AdminWorkspaceActivityDto activity = new AdminWorkspaceActivityDto(
                userRepository.findWorkspaceActivity(),
                guestWorkspaceService.listWorkspaceSummaries()
        );
        return ResponseEntity.ok(ApiResponse.<AdminWorkspaceActivityDto>builder()
                .success(true)
                .message("Workspace activity loaded")
                .data(activity)
                .timestamp(LocalDateTime.now())
                .build());
    }
}
