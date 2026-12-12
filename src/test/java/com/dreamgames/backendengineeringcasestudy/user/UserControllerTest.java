package com.dreamgames.backendengineeringcasestudy.user;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dreamgames.backendengineeringcasestudy.FixedClockConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(UserController.class)
@Import(FixedClockConfiguration.class)
class UserControllerTest {

    private static final String USERS = "/api/v1/users";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @Test
    void createsUserAndReturnsProgress() throws Exception {
        when(userService.createUser(new CreateUserRequest("player_1")))
                .thenReturn(new UserProgressResponse(1, "player_1", 1, 5_000, Country.FRANCE));

        postJson("{\"username\":\"player_1\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.username").value("player_1"))
                .andExpect(jsonPath("$.level").value(1))
                .andExpect(jsonPath("$.coins").value(5_000))
                .andExpect(jsonPath("$.country").value("FRANCE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "a_username_of_20_chr", "Mixed_Case_9", "___", "123"})
    void acceptsValidUsernames(String username) throws Exception {
        when(userService.createUser(any(CreateUserRequest.class)))
                .thenReturn(new UserProgressResponse(1, username, 1, 5_000, Country.TURKEY));

        postJson("{\"username\":\"" + username + "\"}").andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"username\":null}",
                "{\"username\":\"ab\"}",
                "{\"username\":\"a_username_of_21_chrs\"}",
                "{\"username\":\"bad name!\"}",
                "{\"username\":\" player_1\"}",
                "{\"username\":\"player_1 \"}",
                "{\"username\":\"name-1\"}",
                "{\"username\":\"çağrı_1\"}"
            })
    void rejectsInvalidUsername(String body) throws Exception {
        expectValidationFailed(postJson(body))
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("username"));
        verifyNoInteractions(userService);
    }

    @Test
    void reportsEveryRuleAnEmptyUsernameBreaks() throws Exception {
        expectValidationFailed(postJson("{\"username\":\"\"}"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(2)))
                .andExpect(jsonPath("$.fieldErrors[*].field", everyItem(equalTo("username"))));
        verifyNoInteractions(userService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{bad json"})
    void rejectsMissingOrMalformedBody(String body) throws Exception {
        expectValidationFailed(postJson(body)).andExpect(jsonPath("$.fieldErrors", hasSize(0)));
        verifyNoInteractions(userService);
    }

    @Test
    void rejectsNonJsonContentType() throws Exception {
        mockMvc.perform(post(USERS).contentType(MediaType.TEXT_PLAIN).content("player_1"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void returnsConflictWhenUsernameIsTaken() throws Exception {
        when(userService.createUser(any(CreateUserRequest.class))).thenThrow(new UsernameTakenException());

        postJson("{\"username\":\"taken\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USERNAME_TAKEN"))
                .andExpect(jsonPath("$.message").value("This username is already taken."))
                .andExpect(jsonPath("$.path").value(USERS));
    }

    private ResultActions postJson(String body) throws Exception {
        return mockMvc.perform(
                post(USERS).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static ResultActions expectValidationFailed(ResultActions result) throws Exception {
        return result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
}
