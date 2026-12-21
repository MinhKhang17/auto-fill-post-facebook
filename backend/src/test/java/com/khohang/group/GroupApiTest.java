package com.khohang.group;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GroupApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private FbGroupRepository groups;

    @Autowired
    private GroupPostRepository posts;

    @BeforeEach
    void clean() {
        posts.deleteAll();
        groups.deleteAll();
    }

    private void importGroups(String json) throws Exception {
        mvc.perform(post("/api/groups/import").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk());
    }

    @Test
    void importAddsNewGroupsDisabledAndSkipsBadKeys() throws Exception {
        mvc.perform(post("/api/groups/import").contentType(MediaType.APPLICATION_JSON).content("""
                        {"groups":[
                          {"fbKey":"123456","name":"  Chợ   đồ cũ Q7 "},
                          {"fbKey":"cho.do.an","name":"Chợ đồ ăn"},
                          {"fbKey":"123456","name":"trùng"},
                          {"fbKey":"joins","name":"Trang nhóm"},
                          {"fbKey":"../evil","name":"x"}
                        ]}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.added").value(2))
                .andExpect(jsonPath("$.skipped").value(3))
                .andExpect(jsonPath("$.total").value(2));

        mvc.perform(get("/api/groups"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].enabled", everyItem(is(false))))
                .andExpect(jsonPath("$[?(@.fbKey=='123456')].name").value("Chợ đồ cũ Q7"))
                .andExpect(jsonPath("$[?(@.fbKey=='123456')].url").value("https://www.facebook.com/groups/123456/"));
    }

    @Test
    void reimportKeepsUserEditsAndEnabledFilterWorks() throws Exception {
        importGroups("{\"groups\":[{\"fbKey\":\"111\",\"name\":\"Tên gốc\"}]}");
        long id = groups.findByFbKey("111").orElseThrow().getId();

        mvc.perform(put("/api/groups/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Tên tôi đặt\",\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));

        mvc.perform(post("/api/groups/import").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groups\":[{\"fbKey\":\"111\",\"name\":\"Tên mới trên FB\"},{\"fbKey\":\"222\",\"name\":\"B\"}]}"))
                .andExpect(jsonPath("$.added").value(1))
                .andExpect(jsonPath("$.existing").value(1));

        mvc.perform(get("/api/groups").param("enabled", "true"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Tên tôi đặt"))
                .andExpect(jsonPath("$[0].fbName").value("Tên mới trên FB"));
    }

    @Test
    void emptyNameIsRejected() throws Exception {
        importGroups("{\"groups\":[{\"fbKey\":\"333\",\"name\":\"A\"}]}");
        long id = groups.findByFbKey("333").orElseThrow().getId();
        mvc.perform(put("/api/groups/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void postedCountsTowardDailyQuota() throws Exception {
        mvc.perform(put("/api/settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupDailyLimit\":2,\"groupDelayMinSec\":60,\"groupDelayMaxSec\":90}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupDailyLimit").value(2));

        importGroups("{\"groups\":[{\"fbKey\":\"444\",\"name\":\"A\"}]}");
        long id = groups.findByFbKey("444").orElseThrow().getId();

        mvc.perform(get("/api/groups/quota"))
                .andExpect(jsonPath("$.remaining").value(2))
                .andExpect(jsonPath("$.delayMinSec").value(60))
                .andExpect(jsonPath("$.delayMaxSec").value(90));

        mvc.perform(post("/api/groups/" + id + "/posted").contentType(MediaType.APPLICATION_JSON).content("{\"productId\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedToday").value(1))
                .andExpect(jsonPath("$.remaining").value(1));

        mvc.perform(get("/api/groups"))
                .andExpect(jsonPath("$[0].postCount").value(1))
                .andExpect(jsonPath("$[0].lastPostedAt").isNotEmpty());

        mvc.perform(delete("/api/groups/" + id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/groups/quota")).andExpect(jsonPath("$.usedToday").value(0));
    }

    @Test
    void delayMaxBelowMinIsRejected() throws Exception {
        mvc.perform(put("/api/settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupDelayMinSec\":300,\"groupDelayMaxSec\":100}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.groupDelayMaxSec").exists());
    }

    @Test
    void unknownGroupIs404() throws Exception {
        mvc.perform(post("/api/groups/999999/posted")).andExpect(status().isNotFound());
    }
}
