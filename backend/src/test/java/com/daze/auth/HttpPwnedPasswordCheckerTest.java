package com.daze.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class HttpPwnedPasswordCheckerTest {

    // SHA-1("password1234") = E6B6AFBD6D76BB5D2041542D7D2E3FAC5BB05593
    private static final String PREFIX = "E6B6A";
    private static final String SUFFIX = "FBD6D76BB5D2041542D7D2E3FAC5BB05593";

    @Test
    void returnsTrueWhenSuffixListedWithCount() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.pwnedpasswords.com/range/" + PREFIX))
                .andExpect(header("Add-Padding", "true"))
                .andRespond(withSuccess("0000000000000000000000000000000000A:0\r\n" + SUFFIX + ":42\r\n", MediaType.TEXT_PLAIN));
        assertThat(new HttpPwnedPasswordChecker(builder).isPwned("password1234")).isTrue();
    }

    @Test
    void paddingEntriesWithZeroCountAreNotPwned() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.pwnedpasswords.com/range/" + PREFIX))
                .andRespond(withSuccess(SUFFIX + ":0\r\n", MediaType.TEXT_PLAIN));
        assertThat(new HttpPwnedPasswordChecker(builder).isPwned("password1234")).isFalse();
    }

    @Test
    void failsOpenOnTimeout() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.pwnedpasswords.com/range/" + PREFIX))
                .andRespond(request -> { throw new SocketTimeoutException("slow"); });
        assertThat(new HttpPwnedPasswordChecker(builder).isPwned("password1234")).isFalse();
    }
}
