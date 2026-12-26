package com.sahilkumar.krikbuzz.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.sahilkumar.krikbuzz.chat.service.LocalAbuseFilter;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LocalAbuseFilterTest {

    private final LocalAbuseFilter filter = new LocalAbuseFilter();

    @ParameterizedTest
    @ValueSource(strings = {"you are a f.u.c.k.i.n.g joke", "FUUUCK off", "sh4me on you b1tch", "tu chutiya hai", "madarch0d",
            "m a d a r c h o d", "I will kill you", "i'll rape you", "kill yourself", "\u092E\u093E\u0926\u0930\u091A\u094B\u0926", "f\u00FCck you", "BHOSDIKE"})
    void rejectsUnmistakableAbuse(String text) {
        assertThat(filter.isObviousAbuse(text)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"What a brilliant shot!", "killer delivery from Bumrah", "Kohli destroyed the bowling", "attack attack attack!",
            "He murdered that ball", "Scunthorpe fans here", "classic assist from the non striker", "Shami is bowling well",
            "kya shot hai bhai", "I a m so happy", "this pitch is a batting paradise", "class bowling, cocktail of pace and spin"})
    void leavesCricketTalkToTheModerator(String text) {
        assertThat(filter.isObviousAbuse(text)).isFalse();
    }
}
