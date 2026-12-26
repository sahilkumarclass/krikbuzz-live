package com.sahilkumar.krikbuzz.ai;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds every whole number a text mentions, as digits or words, so generated text can be checked against known facts. */
public final class Numbers {

    private static final List<String> CARDINALS = List.of("zero", "one", "two", "three", "four", "five", "six", "seven",
            "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen",
            "eighteen", "nineteen", "twenty");
    private static final List<String> ORDINALS = List.of("zeroth", "first", "second", "third", "fourth", "fifth", "sixth",
            "seventh", "eighth", "ninth", "tenth", "eleventh", "twelfth", "thirteenth", "fourteenth", "fifteenth",
            "sixteenth", "seventeenth", "eighteenth", "nineteenth", "twentieth");
    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private Numbers() {
    }

    public static Set<Integer> in(String text) {
        Set<Integer> found = new TreeSet<>();
        Matcher m = DIGITS.matcher(text);
        while (m.find()) {
            found.add(m.group().length() > 6 ? Integer.MAX_VALUE : Integer.parseInt(m.group()));
        }
        Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^a-z]+")).forEach(word -> {
            int n = Math.max(CARDINALS.indexOf(word), ORDINALS.indexOf(word));
            if (n >= 0) {
                found.add(n);
            }
        });
        return found;
    }
}
