package com.openggf.mods;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

public final class ModApiVersion {
    /**
     * The unpublished candidate for the 0.9 line. It keeps every signature of the published
     * 0.8.0 contract, so mods built with the 0.8 Creator Kit load unchanged. Isolated acts
     * can opt into harder boss encounters. Existing hosts retain the original fights.
     */
    public static final SemanticVersion CURRENT = SemanticVersion.parse("0.9.0");
    public static final List<SemanticVersion> SUPPORTED_CONTRACTS = List.of(
            SemanticVersion.parse("0.8.0"), CURRENT);

    public static boolean supports(VersionRange range) {
        return supports(range, SUPPORTED_CONTRACTS);
    }

    public static String supportedContractsDiagnostic() {
        return SUPPORTED_CONTRACTS.toString();
    }

    static boolean supports(VersionRange range, Collection<SemanticVersion> contracts) {
        Objects.requireNonNull(range, "range");
        return normalizedContracts(contracts).stream().anyMatch(range::contains);
    }

    static String supportedContractsDiagnostic(Collection<SemanticVersion> contracts) {
        return normalizedContracts(contracts).toString();
    }

    private static List<SemanticVersion> normalizedContracts(Collection<SemanticVersion> contracts) {
        ArrayList<SemanticVersion> normalized = new ArrayList<>(
                Objects.requireNonNull(contracts, "contracts"));
        if (normalized.stream().anyMatch(Objects::isNull)) {
            throw new NullPointerException("contracts contains null");
        }
        normalized.sort(SemanticVersion::compareTo);
        return normalized.stream().distinct().toList();
    }

    private ModApiVersion() {
    }
}
