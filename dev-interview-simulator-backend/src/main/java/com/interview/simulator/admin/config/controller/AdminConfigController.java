package com.interview.simulator.admin.config.controller;

import com.interview.simulator.admin.config.dto.ConfigDocument;
import com.interview.simulator.admin.config.dto.ConfigImportReport;
import com.interview.simulator.admin.config.service.AdminConfigService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/config")
public class AdminConfigController {

    private final AdminConfigService adminConfigService;

    public AdminConfigController(AdminConfigService adminConfigService) {
        this.adminConfigService = adminConfigService;
    }

    @GetMapping("/export")
    public ConfigDocument export(@RequestParam(required = false) String profileCodes) {
        return adminConfigService.export(profileCodes);
    }

    @PostMapping("/import")
    public ResponseEntity<ConfigImportReport> importConfig(
            @RequestBody ConfigDocument document,
            @RequestParam(defaultValue = "true") boolean dryRun,
            @RequestParam(defaultValue = "false") boolean overwrite) {
        ConfigImportReport report = adminConfigService.importConfig(document, dryRun, overwrite);
        HttpStatus status = report.errors().isEmpty() ? HttpStatus.OK : HttpStatus.BAD_REQUEST;
        return ResponseEntity.status(status).body(report);
    }
}
