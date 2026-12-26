package com.sahilkumar.krikbuzz.chat.service;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Cheap first pass for unmistakable abuse in English, Hindi and Hinglish, including spaced-out and leetspeak spellings.
 * It can only reject. Everything it lets through still goes to the AI moderator, so it is kept deliberately narrow to
 * avoid flagging cricket talk such as "killer delivery" or "destroyed the bowling".
 */
@Component
public class LocalAbuseFilter {

    /** Matched as whole words after normalisation. */
    private static final Pattern WORDS = Pattern.compile("\\b(" + String.join("|", List.of(
            "f+u+c+k+(e+r+s?|i+n+g?|e+d)?", "motherf\\w+", "m+c+b+c+", "b+i+t+c+h+(es)?", "c+u+n+t+s?", "a+s+s+h+o+l+e+s?",
            "wh+o+r+e+s?", "s+l+u+t+s?", "n+i+g+g+(a|e+r)s?", "f+a+g+(g+o+t+)?s?", "retards?",
            "ch+u+t+i+y+[ae]+(pa)?", "m+a+d+a+r+ch+o+d+", "b+e*h+e*n+ch+o+d+", "bh+o+s+[dh]+i*k+e+", "g+a+a*n+d+u+",
            "r+a+n+d+i+", "h+a+r+a+m+(i|z+a+d+a+)", "l+a+u+d+[aeu]+", "kys")) + ")\\b");
    private static final Pattern THREATS = Pattern.compile(
            "\\b((i('| wi)?ll|gonna|going to) (kill|rape|stab|murder) (you|u|ur|your)\\b|kill yourself|go die)");
    private static final Pattern DEVANAGARI = Pattern.compile(
            "चूतिय|मादरचोद|बहनचोद|बहेनचोद|भोसड़ी|रंडी|हरामज़ाद|हरामजाद|गांडू");

    public boolean isObviousAbuse(String text) {
        if (DEVANAGARI.matcher(Normalizer.normalize(text, Normalizer.Form.NFC)).find()) {
            return true;
        }
        String latin = Normalizer.normalize(text, Normalizer.Form.NFKD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        String plain = latin.replace('0', 'o').replace('1', 'i').replace('3', 'e').replace('4', 'a').replace('5', 's')
                .replace('7', 't').replace('@', 'a').replace('$', 's').replace('!', 'i');
        if (WORDS.matcher(plain).find() || THREATS.matcher(plain).find()) {
            return true;
        }
        // "f.u.c.k" and "c h u t i y a": join runs of single letters split by punctuation or spaces.
        String joined = Pattern.compile("\\b(?:[a-z][\\s.*_\\-]+){2,}[a-z]\\b").matcher(plain)
                .replaceAll(m -> m.group().replaceAll("[^a-z]", ""));
        return !joined.equals(plain) && WORDS.matcher(joined).find();
    }
}
