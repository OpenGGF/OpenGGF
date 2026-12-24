package com.openggf.game;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestOpenSourceLicences {
    @Test
    void indexAndTextsKeepWhatThePackagerWrote() {
        var index = OpenSourceLicences.parse("""
                library\tjackson-core\t2.22.4\tApache-2.0
                document\tNOTICE.md
                document\t../outside.txt
                something else
                document\tthird-party/jackson-core/NOTICE
                """);
        assertEquals(List.of(new OpenSourceLicences.Library("jackson-core", "2.22.4", "Apache-2.0")), index.libraries());
        assertEquals(List.of("NOTICE.md", "third-party/jackson-core/NOTICE"), index.documents());

        assertEquals(List.of("GNU LESSER GENERAL PUBLIC LICENSE Version 2.1, February 1999", "Preamble"),
                OpenSourceLicences.paragraphs("\r\n   GNU LESSER GENERAL PUBLIC LICENSE\r\n"
                        + "  Version 2.1, February 1999\r\n\r\n\r\n  Preamble\n"));
    }

    @Test
    void markdownNoticesReadAsTextWithSectionsPerHeading() {
        var sections = OpenSourceLicences.document("NOTICE.md", """
                # NOTICE

                OpenGGF is under `GPL-3.0-only`, see [the licence](LICENSE).

                ## Nuked OPN2

                Translated to Java.
                - Upstream: [Nuked-OPN2](https://github.com/nukeykt/Nuked-OPN2), commit
                  abc123
                - **Licence:** LGPL-2.1
                """);
        assertEquals(List.of("NOTICE.md", "Nuked OPN2"), sections.stream().map(MenuDetailsScreen.Section::title).toList());
        assertEquals(List.of("OpenGGF is under GPL-3.0-only, see the licence."),
                sections.get(0).rows().stream().map(MenuDetailsScreen.Row::value).toList());
        assertEquals(List.of("Translated to Java.",
                        "- Upstream: Nuked-OPN2 (https://github.com/nukeykt/Nuked-OPN2), commit abc123",
                        "- Licence: LGPL-2.1"),
                sections.get(1).rows().stream().map(MenuDetailsScreen.Row::value).toList());
        assertEquals(List.of("LICENSE"), OpenSourceLicences.document("LICENSE", "text").stream()
                .map(MenuDetailsScreen.Section::title).toList());
    }
}
