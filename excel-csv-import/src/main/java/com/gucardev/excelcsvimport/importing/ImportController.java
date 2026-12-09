package com.gucardev.excelcsvimport.importing;

import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
class ImportController {

    private final ProductImportService imports;

    ImportController(ProductImportService imports) {
        this.imports = imports;
    }

    /**
     * Imports an {@code .xlsx} or {@code .csv}. 200 with the report when everything was saved (or on a dry run);
     * 422 with the errors when the file has any, and then nothing is saved.
     */
    @PostMapping(path = "/api/products/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ImportReport importProducts(@RequestPart("file") MultipartFile file,
                                @RequestParam(defaultValue = "false") boolean dryRun) throws IOException {
        // the multipart limit (spring.servlet.multipart.max-file-size) bounds what is read into memory here
        return imports.importFile(file.getOriginalFilename(), file.getBytes(), dryRun);
    }
}
