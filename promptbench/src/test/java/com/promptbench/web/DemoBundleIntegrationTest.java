package com.promptbench.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.promptbench.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 시연 묶음: 샘플 데이터 넣기, Monaco 로컬 제공. */
@SpringBootTest(properties = {
        "promptbench.llm.mode=mock",
        "promptbench.llm.mock-delay-ms=0",
        "spring.datasource.url=jdbc:h2:mem:demo;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
@DirtiesContext
class DemoBundleIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;

    private JsonNode json(org.springframework.test.web.servlet.RequestBuilder rb) throws Exception {
        return om.readTree(mvc.perform(rb).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void 샘플_데이터를_넣으면_리더보드와_내_기록이_채워지고_두번째는_중복되지_않는다() throws Exception {
        String reg = mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsString(Map.of("nickname", "발표자")))).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String token = om.readTree(reg).path("token").asText();
        JsonNode r = json(post("/api/demo/seed").header(UserService.TOKEN_HEADER, token));
        assertThat(r.path("sessionsAdded").asInt()).isEqualTo(9);
        long pid = r.path("problemId").asLong();
        JsonNode board = json(get("/api/leaderboard").param("problemId", String.valueOf(pid)));
        assertThat(board.path("entries")).hasSizeGreaterThanOrEqualTo(6);
        assertThat(board.path("entries").get(0).path("nickname").asText()).startsWith("샘플-");
        assertThat(board.path("entries").get(0).path("simulated").asBoolean()).isTrue();
        assertThat(board.path("problem").path("title").asText()).startsWith("[샘플]");
        JsonNode again = json(post("/api/demo/seed").header(UserService.TOKEN_HEADER, token));
        assertThat(again.path("sessionsAdded").asInt()).isZero();
    }

    @Test
    void monaco_는_앱_안에서_제공된다() throws Exception {
        mvc.perform(get("/vendor/monaco/vs/loader.js")).andExpect(status().isOk());
        mvc.perform(get("/vendor/monaco/vs/editor/editor.main.js")).andExpect(status().isOk());
    }
}
