package com.codecommitai.repositoryfile.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/repositories")
public class RepositoryFileContentController {

    @PostMapping("/{repositoryId}/files/download")
    public ProblemDetail downloadContents() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.GONE,
                "Download-only refresh has been retired. Use the indexing API to explicitly request a full index update.");
    }
}
