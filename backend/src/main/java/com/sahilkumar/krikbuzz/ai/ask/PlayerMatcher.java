package com.sahilkumar.krikbuzz.ai.ask;

import com.sahilkumar.krikbuzz.player.Player;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Finds which stored players a text refers to. More than one result means the name is ambiguous. */
public final class PlayerMatcher {

    private PlayerMatcher() {
    }

    public static List<Player> find(String text, Collection<Player> players) {
        if (text == null) {
            return List.of();
        }
        Set<String> words = Arrays.stream(text.toLowerCase(Locale.ROOT).replaceAll("'s\\b", "").split("[^\\p{L}]+"))
                .collect(Collectors.toSet());
        long best = players.stream().mapToLong(p -> score(p, words)).max().orElse(0);
        return best == 0 ? List.of() : players.stream().filter(p -> score(p, words) == best).toList();
    }

    private static long score(Player p, Set<String> words) {
        return Arrays.stream(p.getName().toLowerCase(Locale.ROOT).split(" "))
                .filter(part -> words.stream().anyMatch(w -> same(part, w))).count();
    }

    /** Tolerates one typo in longer names, mostly for speech recognition. */
    private static boolean same(String name, String word) {
        return name.equals(word) || (name.length() >= 6 && Math.abs(name.length() - word.length()) <= 1
                && word.length() >= 5 && distanceAtMostOne(name, word));
    }

    private static boolean distanceAtMostOne(String a, String b) {
        int i = 0;
        while (i < Math.min(a.length(), b.length()) && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        String restA = a.substring(i);
        String restB = b.substring(i);
        return restA.isEmpty() && restB.length() <= 1 || restB.isEmpty() && restA.length() <= 1
                || !restA.isEmpty() && restA.substring(1).equals(restB)
                || !restB.isEmpty() && restB.substring(1).equals(restA)
                || !restA.isEmpty() && !restB.isEmpty() && restA.substring(1).equals(restB.substring(1));
    }
}
