package at.itarchitects.fxiconcreator.design;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.commons.text.similarity.JaroWinklerSimilarity;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.IkonHandler;
import org.kordamp.ikonli.IkonProvider;

/** All symbols of the bundled icon fonts, with a search by English keywords. */
public final class IkonCatalog {

    /** @param words the readable part of the literal, e.g. {@code [rocket, launch]} */
    public record Entry(String literal, String pack, List<String> words) {

        public String label() {
            return String.join(" ", words);
        }
    }

    private static final double MIN_SIMILARITY = 0.95;
    private static final JaroWinklerSimilarity SIMILARITY = new JaroWinklerSimilarity();
    /** Packs whose glyphs work well as a large app symbol come first when scores are equal. */
    private static final List<String> PREFERRED = List.of("MaterialDesign", "FontAwesomeSolid", "FluentUiFilled",
            "BootstrapIcons", "Remixicon", "AntDesignIconsFilled");
    /** Packs with logos or special notation: never picked by the search. */
    private static final List<String> NOT_SEARCHED = List.of("SimpleIcons", "FontAwesomeBrands", "Devicons",
            "FileIcons", "Bpmn", "PrestaShopIcons", "Fontelico");

    private static final class Holder {

        private static final IkonCatalog INSTANCE = load();
        private static final List<IkonHandler> HANDLERS = loadHandlers();
    }

    private final Map<String, List<Entry>> packs;
    private final Map<String, List<Entry>> drawable = new ConcurrentHashMap<>();

    IkonCatalog(Collection<Entry> entries) {
        Map<String, List<Entry>> byPack = new TreeMap<>();
        for (Entry entry : entries) {
            byPack.computeIfAbsent(entry.pack(), k -> new ArrayList<>()).add(entry);
        }
        packs = byPack;
    }

    public static IkonCatalog get() {
        return Holder.INSTANCE;
    }

    static IkonHandler handlerFor(String literal) {
        for (IkonHandler handler : Holder.HANDLERS) {
            if (handler.supports(literal)) {
                return handler;
            }
        }
        throw new IllegalArgumentException("Unknown icon: " + literal);
    }

    public List<String> packs() {
        return List.copyOf(packs.keySet());
    }

    /** All drawable icons of a pack. The first call for a pack can take a second. */
    public List<Entry> entries(String pack) {
        return drawable.computeIfAbsent(pack, p -> packs.getOrDefault(p, List.of()).stream()
                .filter(e -> GlyphOutlines.exists(e.literal())).toList());
    }

    public int size() {
        return packs.values().stream().mapToInt(List::size).sum();
    }

    /**
     * Finds symbols for the given keywords, best match first. Earlier keywords weigh more. Icons that
     * look alike because only their pack differs are returned once.
     */
    public List<Entry> search(List<String> keywords, int limit) {
        List<String> terms = keywords.stream().flatMap(k -> words(k).stream()).distinct().toList();
        record Hit(Entry entry, double score) {
        }
        List<Hit> hits = new ArrayList<>();
        for (Map.Entry<String, List<Entry>> pack : packs.entrySet()) {
            if (NOT_SEARCHED.contains(pack.getKey())) {
                continue;
            }
            double packBonus = PREFERRED.stream().anyMatch(pack.getKey()::startsWith) ? 0.3 : 0;
            for (Entry entry : pack.getValue()) {
                double score = score(entry, terms);
                if (score > 0) {
                    hits.add(new Hit(entry, score + packBonus));
                }
            }
        }
        hits.sort(Comparator.comparingDouble(Hit::score).reversed().thenComparing(h -> h.entry().literal()));
        Map<String, Entry> result = new LinkedHashMap<>();
        for (Hit hit : hits) {
            if (!result.containsKey(hit.entry().label()) && GlyphOutlines.exists(hit.entry().literal())) {
                result.put(hit.entry().label(), hit.entry());
            }
            if (result.size() == limit) {
                break;
            }
        }
        return List.copyOf(result.values());
    }

    private static double score(Entry entry, List<String> terms) {
        double score = 0;
        for (int i = 0; i < terms.size(); i++) {
            double best = 0;
            for (String word : entry.words()) {
                best = Math.max(best, similarity(terms.get(i), word));
            }
            score += best * 10 / (i + 1);
        }
        // Every extra word makes the symbol more special: "rocket" beats "rocket launch outline".
        return score == 0 ? 0 : Math.max(0.01, score - 0.5 * (entry.words().size() - 1));
    }

    private static double similarity(String term, String word) {
        if (term.equals(word) || term.equals(word + "s") || word.equals(term + "s")) {
            return 1;
        }
        if (term.length() < 4 || word.length() < 4) {
            return 0;
        }
        double similarity = SIMILARITY.apply(term, word);
        return similarity >= MIN_SIMILARITY ? similarity * 0.8 : 0;
    }

    static List<String> words(String text) {
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")).filter(w -> !w.isEmpty()).toList();
    }

    private static IkonCatalog load() {
        List<Entry> entries = new ArrayList<>();
        for (IkonProvider<?> provider : ServiceLoader.load(IkonProvider.class)) {
            Class<?> type = provider.getIkon();
            Object[] constants = type.getEnumConstants();
            if (constants == null) {
                continue;
            }
            for (Object constant : constants) {
                String literal = ((Ikon) constant).getDescription();
                List<String> words = words(literal);
                // The first word is the prefix of the pack.
                if (words.size() > 1 && !literal.endsWith("-none")) {
                    entries.add(new Entry(literal, type.getSimpleName(), words.subList(1, words.size())));
                }
            }
        }
        return new IkonCatalog(entries);
    }

    private static List<IkonHandler> loadHandlers() {
        List<IkonHandler> handlers = new ArrayList<>();
        ServiceLoader.load(IkonHandler.class).forEach(handlers::add);
        return handlers;
    }
}
