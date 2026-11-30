package com.codecommitai.repositoryfile.service;

import com.codecommitai.github.service.GitHubService;
import com.codecommitai.github.dto.GitHubBlobResponse;
import com.codecommitai.repository.entity.Repository;
import com.codecommitai.security.source.SensitiveSourcePolicy;
import org.springframework.stereotype.Service;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class RepositoryFileContentService {
    private final GitHubService github;
    public RepositoryFileContentService(GitHubService github) { this.github = github; }

    public String download(Repository repo, String sha) {
        return decode(github.getBlob(repo.getOwner(), repo.getName(), sha), sha);
    }

    public String downloadPublic(Repository repo, String sha) {
        return decode(github.getPublicBlob(repo, sha), sha);
    }

    public static String decode(GitHubBlobResponse blob, String sha) {
        if (blob == null || !sha.equals(blob.sha()) || blob.content() == null
                || !"base64".equalsIgnoreCase(blob.encoding()) || blob.size() == null || blob.size() < 0
                || blob.size() > SensitiveSourcePolicy.MAX_SOURCE_BYTES
                || blob.content().length() > 2 * SensitiveSourcePolicy.MAX_SOURCE_BYTES) {
            throw new IllegalStateException("Missing or incomplete GitHub blob");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(blob.content().replace("\r", "").replace("\n", ""));
        } catch (IllegalArgumentException invalidEncoding) {
            throw new IllegalStateException("Invalid GitHub blob encoding");
        }
        if (blob.size() != bytes.length || !matchesBlob(bytes, sha)) {
            throw new IllegalStateException("GitHub blob integrity check failed");
        }
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new IllegalStateException("Source is not valid UTF-8");
        }
    }

    public static boolean matchesBlob(byte[] bytes, String sha) {
        if (sha == null || (sha.length() != 40 && sha.length() != 64)) return false;
        try {
            var digest = MessageDigest.getInstance(sha.length() == 40 ? "SHA-1" : "SHA-256");
            digest.update(("blob " + bytes.length + "\0").getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest.digest(bytes)).equals(sha);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
