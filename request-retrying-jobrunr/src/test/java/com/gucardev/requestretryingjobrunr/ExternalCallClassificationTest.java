package com.gucardev.requestretryingjobrunr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import com.gucardev.requestretryingjobrunr.integration.RestClients;
import com.gucardev.requestretryingjobrunr.integration.payment.PaymentClient;
import com.gucardev.requestretryingjobrunr.integration.payment.PaymentClient.CapturePaymentRequest;
import com.gucardev.requestretryingjobrunr.outbound.ExternalCallException;
import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * Every client uses the shared RestClients error handling, so one client is enough to test the classification
 * that decides whether JobRunr retries.
 */
class ExternalCallClassificationTest {

    private static final CapturePaymentRequest REQUEST = new CapturePaymentRequest("ORD-1", BigDecimal.TEN, "EUR");

    private MockRestServiceServer server;
    private PaymentClient client;

    @BeforeEach
    void setUp() {
        var builder = RestClients.withErrorHandling(RestClient.builder().baseUrl("http://payment"), "payment");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new PaymentClient(builder.build());
    }

    @Test
    void returnsResultAndSendsIdempotencyKey() {
        server.expect(requestTo("http://payment/captures"))
                .andExpect(header("Idempotency-Key", "key-1"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"paymentId\":\"PAY-1\"}"));

        assertThat(client.capture(REQUEST, "key-1").paymentId()).isEqualTo("PAY-1");
    }

    @ParameterizedTest
    @CsvSource({"500,true", "502,true", "503,true", "504,true", "429,true", "408,true",
            "400,false", "401,false", "404,false", "422,false"})
    void classifiesHttpErrors(int status, boolean retryable) {
        server.expect(requestTo("http://payment/captures")).andRespond(withStatus(HttpStatus.valueOf(status)));

        var e = catchThrowableOfType(ExternalCallException.class, () -> client.capture(REQUEST, "key-1"));

        assertThat(e.isRetryable()).isEqualTo(retryable);
        assertThat(e.getHttpStatus()).isEqualTo(status);
        assertThat(e.getApi()).isEqualTo("payment");
    }

    @Test
    void timeoutIsRetryable() {
        server.expect(requestTo("http://payment/captures")).andRespond(withException(new SocketTimeoutException()));

        var e = catchThrowableOfType(ExternalCallException.class, () -> client.capture(REQUEST, "key-1"));

        assertThat(e.isRetryable()).isTrue();
    }

    @Test
    void unreadableResponseIsRetryable() {
        // Same path as a read timeout while the body is being read: a RestClientException, not ResourceAccessException.
        server.expect(requestTo("http://payment/captures"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{broken"));

        var e = catchThrowableOfType(ExternalCallException.class, () -> client.capture(REQUEST, "key-1"));

        assertThat(e.isRetryable()).isTrue();
    }
}
