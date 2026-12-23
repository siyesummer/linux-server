package com.siyesummer.linuxserver.controller;

import com.siyesummer.linuxserver.config.LogAdminConfig;
import com.siyesummer.linuxserver.config.WebCorsConfig;
import com.siyesummer.linuxserver.service.LogQueryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {LogQueryController.class, HealthController.class},
        properties = "LOG_ADMIN_TOKEN=" + LogAdminTest.TOKEN)
@Import({LogAdminConfig.class, WebCorsConfig.class})
class LogAdminTest {
    static final String TOKEN = "short-test!";
    private static final String URL = "/api/logs/query";

    @Autowired MockMvc mvc;
    @MockBean LogQueryService logs;

    @Test
    void queryParametersCannotGrantIpAccess() throws Exception {
        mvc.perform(get(URL).param("token", TOKEN).param("showIp", "true"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(post(URL).contentType("application/json").content("{\"showIp\":true}"))
                .andExpect(status().isOk());
        verify(logs, times(2)).query(any(), eq(false));
    }

    @Test
    void invalidCredentialsDoNotGrantIpAccess() throws Exception {
        mvc.perform(post(URL).header("Authorization", "Bearer wrong").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(URL).header("Authorization", "Bearer " + TOKEN, "Bearer other"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/health")).andExpect(status().isOk());
        verifyNoInteractions(logs);
    }

    @Test
    void acceptsBrowserPreflightAndBothAuthenticatedMethods() throws Exception {
        mvc.perform(options(URL).header("Origin", "http://localhost:8080")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk()).andExpect(header().exists("Access-Control-Allow-Headers"));
        mvc.perform(get(URL).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(post(URL).header("Authorization", "Bearer " + TOKEN)
                        .contentType("application/json").content("{\"service\":\"socket\",\"keyword\":\"connect\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        verify(logs).query(argThat(q -> "socket".equals(q.getService()) && "connect".equals(q.getKeyword())), eq(true));
    }

    @Test
    void unconfiguredTokenStillAllowsGuestAccess() {
        for (String token : new String[]{"", "   "}) {
            var response = new MockHttpServletResponse();
            var config = new LogAdminConfig(token);
            var request = new MockHttpServletRequest();
            assertTrue(config.preHandle(request, response, this));
            assertEquals(false, request.getAttribute(LogAdminConfig.SHOW_IP));
            request.addHeader("Authorization", "Bearer " + TOKEN);
            assertFalse(config.preHandle(request, response, this));
            assertEquals(503, response.getStatus());
        }
    }
}
