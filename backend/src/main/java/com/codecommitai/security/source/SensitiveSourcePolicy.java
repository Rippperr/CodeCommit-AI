package com.codecommitai.security.source;

import com.codecommitai.exception.InvalidRequestException;
import com.codecommitai.exception.ResourceNotFoundException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class SensitiveSourcePolicy {
    public static final int MAX_SOURCE_BYTES = 1_048_576;
    public enum PathDecision { ALLOWED, EXCLUDED_SENSITIVE_PATH, EXCLUDED_MALFORMED_PATH }
    private static final Set<String> NAMES = Set.of(".envrc", ".netrc", "_netrc", ".npmrc", ".pypirc", ".git-credentials",
            ".gitcookies", ".credentials", "credentials", "credentials.json", "credential.json", "service-account.json",
            "service_account.json", "application_default_credentials.json", "kubeconfig",
            "id_rsa", "id_dsa", "id_ecdsa", "id_ed25519", "identity");
    private static final Set<String> SUFFIXES = Set.of(".pem", ".key", ".ppk", ".p12", ".pfx", ".jks",
            ".jceks", ".keystore", ".tfstate", ".tfstate.backup", ".kdbx");
    private static final Pattern ENCODED = Pattern.compile("%[a-fA-F0-9]{2}");

    private SensitiveSourcePolicy() {}

    public static PathDecision pathDecision(String path) {
        if (path == null || path.length() > MAX_SOURCE_BYTES || path.isBlank() || path.startsWith("/") || path.startsWith("\\")
                || (path.length() > 1 && Character.isLetter(path.charAt(0)) && path.charAt(1) == ':')
                || path.chars().anyMatch(Character::isISOControl) || !wellFormedUnicode(path)) {
            return PathDecision.EXCLUDED_MALFORMED_PATH;
        }
        // Backslashes are checked as separators to catch sensitive Windows-style paths.
        String[] segments = path.replace('\\', '/').toLowerCase(Locale.ROOT).split("/", -1);
        for (String segment : segments) {
            if (segment.isBlank() || segment.equals(".") || segment.equals("..") || !segment.equals(segment.stripTrailing())) {
                return PathDecision.EXCLUDED_MALFORMED_PATH;
            }
            if (segment.equals(".env") || segment.startsWith(".env.") || NAMES.contains(segment)
                    || segment.equals(".aws") || segment.equals(".ssh") || segment.equals(".kube")
                    || segment.equals(".azure") || segment.equals(".terraform") || segment.equals(".gnupg")
                    || SUFFIXES.stream().anyMatch(segment::endsWith)
                    || segment.contains(".tfstate.")
                    || segment.endsWith("-credentials.json") || segment.endsWith("-service-account.json")) {
                return PathDecision.EXCLUDED_SENSITIVE_PATH;
            }
        }
        String normalized = "/" + String.join("/", segments);
        if (normalized.endsWith("/.docker/config.json") || normalized.contains("/.config/gcloud/")) {
            return PathDecision.EXCLUDED_SENSITIVE_PATH;
        }
        return safeText(path) ? PathDecision.ALLOWED : PathDecision.EXCLUDED_SENSITIVE_PATH;
    }

    public static boolean allowedPath(String path) {
        return pathDecision(path) == PathDecision.ALLOWED;
    }

    public static boolean allowedHttpPath(String path) {
        return allowedPath(path) && path.indexOf('\\') < 0 && !ENCODED.matcher(path).find();
    }

    public static boolean safeText(String text) {
        return text != null && text.length() <= MAX_SOURCE_BYTES
                && text.indexOf('\0') < 0 && wellFormedUnicode(text) && SecretDetector.detect(text).isEmpty();
    }

    private static boolean wellFormedUnicode(String text) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isHighSurrogate(ch)) {
                if (++i == text.length() || !Character.isLowSurrogate(text.charAt(i))) return false;
            } else if (Character.isLowSurrogate(ch)) {
                return false;
            }
        }
        return true;
    }

    public static boolean safeSource(String path, String source) {
        return allowedPath(path) && safeText(source)
                && source.getBytes(StandardCharsets.UTF_8).length <= MAX_SOURCE_BYTES;
    }

    public static void requireUserText(String text) {
        if (!safeText(text)) throw new InvalidRequestException("Input rejected by sensitive content policy");
    }

    public static void requireSource(String path, String source) {
        if (!safeSource(path, source)) throw new ResourceNotFoundException("Source unavailable");
    }

    public static void requireProviderText(String text) {
        if (!safeText(text)) throw new IllegalStateException("Provider text rejected by sensitive content policy");
    }
}
