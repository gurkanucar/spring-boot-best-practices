package com.gucardev.excelcsvimport.importing;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gucardev.excelcsvimport.product.ProductRepository;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = "product-import.max-unzipped=1MB")
@AutoConfigureMockMvc
class ImportApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ProductRepository products;

    @BeforeEach
    void empty() {
        products.deleteAll();
    }

    private ResultActions upload(String filename, byte[] bytes, String... dryRun) throws Exception {
        var request = multipart("/api/products/imports").file(new MockMultipartFile("file", filename, null, bytes));
        if (dryRun.length > 0) {
            request.param("dryRun", dryRun[0]);
        }
        return mvc.perform(request);
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void aCsvIsImportedAndTheProductsCanBeListed() throws Exception {
        upload("products.csv", utf8("sku;name;price\nA-1;Kurşun kalem;12.50\n"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applied").value(true))
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.errors").isEmpty());

        mvc.perform(get("/api/products"))
                .andExpect(jsonPath("$[0].sku").value("A-1"))
                .andExpect(jsonPath("$[0].name").value("Kurşun kalem"))
                .andExpect(jsonPath("$[0].price").value(12.5));
    }

    @Test
    void anXlsxIsImported() throws Exception {
        upload("products.xlsx", Workbooks.xlsx(new Object[] {"sku", "name", "price"},
                new Object[] {"A-1", "Pen", new BigDecimal("3")}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1));
    }

    @Test
    void aDryRunSavesNothing() throws Exception {
        upload("products.csv", utf8("sku,name,price\nA-1,Pen,1\n"), "true")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applied").value(false))
                .andExpect(jsonPath("$.created").value(1));

        mvc.perform(get("/api/products")).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void aFileWithErrorsIs422AndSavesNothing() throws Exception {
        upload("products.csv", utf8("sku,name,price\nA-1,Pen,1\nA-2,Ink,1.234\n"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IMPORT_INVALID"))
                .andExpect(jsonPath("$.errorCount").value(1))
                .andExpect(jsonPath("$.errors[0].row").value(3))
                .andExpect(jsonPath("$.errors[0].field").value("price"))
                .andExpect(jsonPath("$.errors[0].code").value("AMBIGUOUS_NUMBER"));

        mvc.perform(get("/api/products")).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void otherFilesAre415() throws Exception {
        upload("products.pdf", utf8("%PDF-1.7"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_FILE"));
        upload("products.csv", "sku,name\nA-1,Kurşun\n".getBytes(Charset.forName("windows-1254")))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("NOT_UTF8"))
                .andExpect(jsonPath("$.detail").value(containsString("CSV UTF-8")));
    }

    @Test
    void aZipBombIs413() throws Exception {
        upload("products.xlsx", Workbooks.zipOfZeros("xl/worksheets/sheet1.xml", 5 * 1024 * 1024))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.code").value("UNZIPPED_TOO_LARGE"));
    }

    @Test
    void aRequestWithoutAFileIs400() throws Exception {
        mvc.perform(multipart("/api/products/imports").param("dryRun", "true"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void everySpringMvcErrorGetsACodeOfItsStatus() throws Exception {
        mvc.perform(get("/api/products/imports"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        mvc.perform(get("/api/nothing-here"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }
}
