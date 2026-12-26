package fr.eriniumgroup.mcef.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MCEFDownloaderUrlTest {

    @Test
    void lesNativesSontSousLeTagNatifsDuCommitDuFork() {
        MCEFPlatform p = MCEFPlatform.getPlatform();
        MCEFDownloader d = new MCEFDownloader("https://h", "abc123", p);
        assertEquals("https://h/natifs-abc123/" + p.getNormalizedName() + ".tar.gz", d.getJavaCefDownloadUrl());
        assertEquals("https://h/natifs-abc123/" + p.getNormalizedName() + ".tar.gz.sha256", d.getJavaCefChecksumDownloadUrl());
    }
}
