package com.askrepo.backend.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.askrepo.backend.config.CrosConfig;
import com.askrepo.backend.config.SecurityConfig;
import com.askrepo.backend.dto.RepositoryResponse;
import com.askrepo.backend.entity.IndexStatus;
import com.askrepo.backend.entity.User;
import com.askrepo.backend.exceptions.ConflictException;
import com.askrepo.backend.security.AppUserPrincipal;
import com.askrepo.backend.security.CurrentUser;
import com.askrepo.backend.security.GithubOAuth2UserService;
import com.askrepo.backend.services.RepoService;
import com.askrepo.backend.services.indexing.IndexingService;

@WebMvcTest(RepoController.class)
@Import({ SecurityConfig.class, CrosConfig.class, CurrentUser.class })
class RepoControllerTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RepoService repoService;

    @MockitoBean
    private IndexingService indexingService;

    @MockitoBean
    private GithubOAuth2UserService githubOAuth2UserService;

    private static OAuth2LoginRequestPostProcessor loggedInAs(UUID userId) {
        User user = User.builder().id(userId).githubId(42L).githubUsername("octocat").build();
        return oauth2Login().oauth2User(new AppUserPrincipal(user, Map.of("id", 42)));
    }

    private static RepositoryResponse repoResponse(UUID id, String fullName, IndexStatus status) {
        return new RepositoryResponse(id, 1L, "octo", "demo", fullName, false, "main", "Java",
                null, null, status, null, 0, 0, 0, null);
    }

    @Test
    void listRepos_authenticatedWithoutRefresh_returnsUsersReposFromDatabaseOnly() throws Exception {
        UUID repoId = UUID.randomUUID();
        when(repoService.listSorted(USER_ID))
                .thenReturn(List.of(repoResponse(repoId, "octo/demo", IndexStatus.READY)));

        mockMvc.perform(get("/api/repos").param("refresh", "false").with(loggedInAs(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(repoId.toString()))
                .andExpect(jsonPath("$[0].fullName").value("octo/demo"))
                .andExpect(jsonPath("$[0].indexStatus").value("READY"));

        verify(repoService, never()).syncAndListRepo(any());
    }

    @Test
    void listRepos_noSession_returns401AndNeverCallsService() throws Exception {
        mockMvc.perform(get("/api/repos"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(repoService);
    }

    @Test
    void startIndexing_alreadyRunning_returns409WithMessageAndDoesNotStartJob() throws Exception {
        UUID repoId = UUID.randomUUID();
        when(indexingService.startIndexing(repoId, USER_ID))
                .thenThrow(new ConflictException("Repository octo/demo is already being indexed"));

        mockMvc.perform(post("/api/repos/{id}/index", repoId).with(loggedInAs(USER_ID)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Repository octo/demo is already being indexed"));

        verify(indexingService, never()).indexAsync(any(), any());
    }
}
