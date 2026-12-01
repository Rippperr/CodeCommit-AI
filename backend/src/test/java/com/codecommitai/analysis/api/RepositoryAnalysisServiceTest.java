package com.codecommitai.analysis.api;

import com.codecommitai.exception.ResourceNotFoundException;
import com.codecommitai.repository.service.PublicRepositoryAccess;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RepositoryAnalysisServiceTest {
    @Test void deniedPublicAccessPrecedesAnySnapshotOrGraphWork() {
        var access = mock(PublicRepositoryAccess.class);
        var snapshots = mock(AnalysisSnapshot.class);
        UUID id = UUID.randomUUID();
        when(access.require(id)).thenThrow(new ResourceNotFoundException("Unavailable"))
                .thenThrow(org.springframework.web.client.HttpClientErrorException.create(
                        org.springframework.http.HttpStatus.FORBIDDEN,"Denied",null,null,null));
        assertThrows(ResourceNotFoundException.class, () -> new RepositoryAnalysisService(access,snapshots).load(id));
        assertThrows(ResourceNotFoundException.class, () -> new RepositoryAnalysisService(access,snapshots).load(id));
        verifyNoInteractions(snapshots);
    }
}
