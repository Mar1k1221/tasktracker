package com.example.tasktracker.controller;

import com.example.tasktracker.dto.ExportResponse;
import com.example.tasktracker.service.ExportService;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/exports")
public class ExportController {

    private final ExportService exportService;

    public ExportController(ExportService exportService) {
        this.exportService = exportService;
    }


    @PostMapping
    public ResponseEntity<ExportResponse> request(
            @AuthenticationPrincipal Jwt jwt) {

        ExportResponse export = exportService.request(jwt.getSubject());

        return ResponseEntity.accepted()
                .location(URI.create("/api/exports/" + export.getId()))
                .body(export);
    }


    @GetMapping("/{id}")
    public ExportResponse getStatus(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt) {

        return exportService.getStatus(id, jwt.getSubject());
    }


    @GetMapping("/{id}/file")
    public ResponseEntity<String> getFile(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt) {

        String csv = exportService.getFile(id, jwt.getSubject());

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"tasks-" + id + ".csv\""
                )
                .body(csv);
    }
}