package com.siyesummer.linuxserver.controller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HealthControllerTest {

    @Test
    void returnsUpWithoutCallingExternalDependencies() {
        assertEquals("UP", new HealthController().health().get("status"));
    }
}
