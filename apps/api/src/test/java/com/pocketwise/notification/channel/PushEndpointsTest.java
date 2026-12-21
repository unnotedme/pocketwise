package com.pocketwise.notification.channel;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PushEndpointsTest {

    @Test
    void allowsTheBrowsersPushServicesOnly() {
        assertThat(PushEndpoints.allowed("https://fcm.googleapis.com/fcm/send/abc")).isTrue();
        assertThat(PushEndpoints.allowed("https://updates.push.services.mozilla.com/wpush/v2/abc")).isTrue();
        assertThat(PushEndpoints.allowed("https://web.push.apple.com/QGx")).isTrue();
        assertThat(PushEndpoints.allowed("https://wns2-bl2p.notify.windows.com/w/?token=x")).isTrue();

        assertThat(PushEndpoints.allowed("http://fcm.googleapis.com/fcm/send/abc")).isFalse();
        assertThat(PushEndpoints.allowed("https://169.254.169.254/latest")).isFalse();
        assertThat(PushEndpoints.allowed("https://localhost/x")).isFalse();
        assertThat(PushEndpoints.allowed("https://fcm.googleapis.com.evil.example/x")).isFalse();
        assertThat(PushEndpoints.allowed("https://evilpush.apple.com.example/x")).isFalse();
        assertThat(PushEndpoints.allowed("https://user@fcm.googleapis.com/x")).isFalse();
        assertThat(PushEndpoints.allowed("https://fcm.googleapis.com:8443/x")).isFalse();
        assertThat(PushEndpoints.allowed("not a url")).isFalse();
    }
}
