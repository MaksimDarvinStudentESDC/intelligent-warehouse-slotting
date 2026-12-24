package com.warehouse.slotting.dataimport;

import com.warehouse.slotting.tracing.WarehouseSpan;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/imports/{type:products|zones|locations|compat_groups|compat_conflicts|batches|outbound_history}")
public class ProductImportController {
    private final ProductImportService imports;

    public ProductImportController(ProductImportService imports) {
        this.imports = imports;
    }

    public record Accepted(long id) {}

    @WarehouseSpan("warehouse.import.submit")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Accepted submit(@PathVariable ProductImportService.Type type, @RequestParam long warehouseId, @RequestParam MultipartFile file,
                           @AuthenticationPrincipal Jwt jwt) throws IOException {
        return new Accepted(imports.submit(type, warehouseId, Long.parseLong(jwt.getSubject()),
                file.getOriginalFilename(), file.getBytes()));
    }

    @GetMapping("/{id}")
    public ProductImportService.Job status(@PathVariable ProductImportService.Type type, @PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        return imports.status(type, id, Long.parseLong(jwt.getSubject()));
    }
}
