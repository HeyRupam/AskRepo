package com.askrepo.backend.services.indexing;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.VectorStore;

import com.askrepo.backend.entity.IndexStatus;
import com.askrepo.backend.entity.Repository;
import com.askrepo.backend.exceptions.ConflictException;
import com.askrepo.backend.repository.RepoRepository;
import com.askrepo.backend.services.UserServices;
import com.askrepo.backend.services.github.GithubApiClient;
import com.askrepo.backend.services.github.GithubRateLimiter;

class IndexingServiceTest {

    private final RepoRepository repoRepository = mock(RepoRepository.class);
    private final IndexingService indexingService = new IndexingService(
            repoRepository,
            mock(UserServices.class),
            mock(GithubApiClient.class),
            new CodeFileFilter(),
            mock(CodeChunker.class),
            mock(GithubRateLimiter.class),
            mock(VectorStore.class));

    @Test
    void startIndexing_alreadyRunning_throwsConflictWithoutReloadingRepository() {
        UUID repoId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Repository repo = Repository.builder().id(repoId).fullName("octo/demo")
                .indexStatus(IndexStatus.INDEXING).build();
        when(repoRepository.findByIdAndUserId(repoId, userId)).thenReturn(Optional.of(repo));
        when(repoRepository.markIndexingIfNotRunning(any(), any(), any(Instant.class))).thenReturn(0);

        assertThatThrownBy(() -> indexingService.startIndexing(repoId, userId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Repository octo/demo is already being indexed");

        verify(repoRepository, never()).findById(any());
    }
}
