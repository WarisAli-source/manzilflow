package com.manzilflow;

import com.manzilflow.company.repository.CompanyRepository;
import com.manzilflow.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties")
class AuthIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CompanyRepository companyRepository;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
        companyRepository.deleteAll();
    }

    @Test
    void registerAndLoginCompanyAdmin() throws Exception {
        String registrationResponse = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType("application/json")
                        .content("""
                                {
                                  "companyName": "Fast Freight",
                                  "companyEmail": "office@fastfreight.test",
                                  "companyPhone": "+123456789",
                                  "gstNumber": "GST001",
                                  "address": "Main Road",
                                  "firstName": "Waris",
                                  "lastName": "Ali",
                                  "email": "admin@fastfreight.test",
                                  "password": "password123"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.role").value("COMPANY_ADMIN"))
                .andReturn().getResponse().getContentAsString();

        com.fasterxml.jackson.databind.JsonNode registration =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(registrationResponse);
        String token = registration.get("accessToken").asText();

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                        "/api/v1/company")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Fast Freight"));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                        "/api/v1/company")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("""
                                {
                                  "companyName": "Fast Freight Updated",
                                  "email": "updated@fastfreight.test",
                                  "phone": "+987654321",
                                  "gstNumber": "GST002",
                                  "address": "New Road"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Fast Freight Updated"));

        String userResponse = mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("""
                                {
                                  "firstName": "Sam",
                                  "lastName": "Dispatcher",
                                  "email": "dispatcher@fastfreight.test",
                                  "password": "password123",
                                  "role": "DISPATCHER"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("dispatcher@fastfreight.test"))
                .andReturn().getResponse().getContentAsString();

        com.fasterxml.jackson.databind.JsonNode createdUser =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(userResponse);
        long dispatcherId = createdUser.get("id").asLong();

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                        "/api/v1/users")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.email == 'dispatcher@fastfreight.test')]")
                        .exists());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                        "/api/v1/users/" + dispatcherId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType("application/json")
                        .content("""
                                {
                                  "email": "admin@fastfreight.test",
                                  "password": "password123"
                                }
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());
    }
}
