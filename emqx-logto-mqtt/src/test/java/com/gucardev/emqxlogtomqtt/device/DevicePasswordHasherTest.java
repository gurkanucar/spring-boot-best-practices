package com.gucardev.emqxlogtomqtt.device;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DevicePasswordHasherTest {

    DevicePasswordHasher hasher = new DevicePasswordHasher();

    @Test
    void hashIsTheLowerCaseHexSha256() {
        assertThat(hasher.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void sameInputGivesTheSameHash() {
        assertThat(hasher.hash("s3cret")).isEqualTo(hasher.hash("s3cret"));
    }

    @Test
    void matchesAcceptsTheRightPasswordOnly() {
        String stored = hasher.hash("s3cret");
        assertThat(hasher.matches("s3cret", stored)).isTrue();
        assertThat(hasher.matches("wrong", stored)).isFalse();
    }

    @Test
    void nullAndEmptyNeverMatch() {
        String stored = hasher.hash("s3cret");
        assertThat(hasher.matches(null, stored)).isFalse();
        assertThat(hasher.matches("", stored)).isFalse();
        assertThat(hasher.matches("s3cret", null)).isFalse();
        assertThat(hasher.matches("s3cret", "")).isFalse();
    }
}
