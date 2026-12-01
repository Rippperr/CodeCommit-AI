package com.codecommitai.analysis.api;

import com.codecommitai.analysis.dependency.DependencyAnalysis;
import com.codecommitai.repository.service.PublicRepositoryAccess;
import com.codecommitai.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.util.UUID;

@Service
public class RepositoryAnalysisService {
    private final PublicRepositoryAccess access;
    private final AnalysisSnapshot snapshots;

    public RepositoryAnalysisService(PublicRepositoryAccess access, AnalysisSnapshot snapshots) {
        this.access = access;
        this.snapshots = snapshots;
    }
    AnalysisView load(UUID requested) {
        UUID repository;
        try {
            repository = access.require(requested).getId();
        } catch (HttpClientErrorException.Forbidden | HttpClientErrorException.Unauthorized unavailable) {
            throw new ResourceNotFoundException("Repository not found");
        }
        var snapshot = snapshots.capture(repository);
        try {
            var graph = new DependencyAnalysis().build(repository, snapshot.sources(),
                    DependencyAnalysis.Limits.DEFAULT, snapshot.complete());
            return new AnalysisView(graph, snapshot.identity(), snapshot.unsupported()
                    || (snapshot.complete() && graph.incompleteInput()));
        } catch (DependencyAnalysis.LimitExceeded exceeded) {
            throw AnalysisSnapshot.limit();
        }
    }
}
