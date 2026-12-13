package world.hv2.umami.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import world.hv2.umami.services.EndpointPolicy.Verdict;

class EndpointPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {"https://umami.example.com/api/send", "HTTPS://10.0.0.5/api/send"})
    void httpsIsAllowed(String url) {
        assertEquals(Verdict.ALLOWED, EndpointPolicy.check(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://localhost:3000/api/send", "http://127.0.0.1/api/send", "http://127.8.9.10/x",
        "http://[::1]:3000/api/send", "http://10.1.2.3/api/send", "http://172.16.0.1/x",
        "http://172.31.255.255/x", "http://192.168.1.20:3000/api/send"})
    void plainHttpOnLanIsAllowedWithWarning(String url) {
        assertEquals(Verdict.ALLOWED_PLAINTEXT_LAN, EndpointPolicy.check(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://umami.example.com/api/send", "http://8.8.8.8/api/send", "http://172.32.0.1/x",
        "http://172.15.0.1/x", "http://192.169.0.1/x", "http://localhost.evil.com/x",
        "http://10.0.0.1.nip.io/x", "ftp://10.0.0.1/x", "not a url", "", "https://user:pw@host/x"})
    void everythingElseIsRejected(String url) {
        assertEquals(Verdict.REJECTED, EndpointPolicy.check(url));
    }
}
