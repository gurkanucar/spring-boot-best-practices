package com.gucardev.excelcsvimport.importing;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Limits of one import. The file size itself is limited by {@code spring.servlet.multipart.max-file-size}.
 *
 * @param maxRows       data rows (blank rows not counted)
 * @param maxColumns    header columns
 * @param maxCellLength characters in one cell
 * @param maxUnzipped   bytes all entries of an {@code .xlsx} inflate to together (zip-bomb guard)
 * @param maxErrors     errors listed in a report (all of them are counted)
 */
@ConfigurationProperties("product-import")
public record ImportProperties(@DefaultValue("10000") int maxRows, @DefaultValue("50") int maxColumns,
                               @DefaultValue("4096") int maxCellLength, @DefaultValue("50MB") DataSize maxUnzipped,
                               @DefaultValue("200") int maxErrors) {
}
