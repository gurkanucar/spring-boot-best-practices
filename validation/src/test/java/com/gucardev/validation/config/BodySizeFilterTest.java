package com.gucardev.validation.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.ServletRequest;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;

// Which requests the filter wraps. Multipart is read by Tomcat itself, so an HTTP test cannot tell.
class BodySizeFilterTest {

    private final BodySizeFilter filter = new BodySizeFilter(DataSize.ofKilobytes(10));

    private ServletRequest passedOn(String contentType) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/basic/users");
        request.setContentType(contentType);
        AtomicReference<ServletRequest> seen = new AtomicReference<>();
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> seen.set(req));
        assertThat(seen.get()).isNotNull();
        return seen.get() == request ? null : seen.get();
    }

    @Test
    void multipartIsPassedOnUnwrapped() throws Exception {
        assertThat(passedOn("multipart/form-data; boundary=x")).isNull();
        assertThat(passedOn("Multipart/Form-Data; boundary=x")).isNull();
    }

    @Test
    void jsonIsWrapped() throws Exception {
        assertThat(passedOn("application/json")).isNotNull();
    }
}
