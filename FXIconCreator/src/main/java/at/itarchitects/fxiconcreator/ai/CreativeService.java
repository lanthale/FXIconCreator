package at.itarchitects.fxiconcreator.ai;

import at.itarchitects.fxiconcreator.design.IkonCatalog;
import at.itarchitects.fxiconcreator.design.IkonCatalog.Entry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.DoubleConsumer;

/** Turns words into icon designs. All methods return at once; results arrive on a background thread. */
public final class CreativeService implements AutoCloseable {

    /** @param smaller id of the next smaller model, or null */
    public record Model(String id, String label, long bytes, boolean installed, String smaller) {
    }

    public enum Reason {
        OK, NO_NATIVE_LIBRARY, TOO_LITTLE_MEMORY, TOO_SLOW
    }

    /**
     * @param recommended id of the model that suits this computer, empty if none does
     * @param usable false if no model can run here at all
     */
    public record Status(Optional<String> recommended, Reason reason, boolean usable, List<Model> models) {

        public Model model(String id) {
            return models.stream().filter(m -> m.id().equals(id)).findFirst().orElse(models.getLast());
        }
    }

    /** @param seconds how long the model took for the blueprint */
    public record Proposal(List<Variant> variants, double seconds) {
    }

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final int CANDIDATES = 24;
    /** Used if none of the keywords matches any symbol. */
    private static final List<String> FALLBACK = List.of("star", "shape", "cube");

    private final AiClient client;
    private final IkonCatalog catalog;

    CreativeService(AiClient client, IkonCatalog catalog) {
        this.client = client;
        this.catalog = catalog;
    }

    /** Empty if the worker is not part of this installation. */
    public static Optional<CreativeService> find(Path models) {
        return WorkerLocator.command(models).map(c -> new CreativeService(new AiClient(c), IkonCatalog.get()));
    }

    public CompletableFuture<Status> probe() {
        return client.send(request("probe", null), p -> { }).thenApply(answer -> {
            List<Model> models = answer.path("models").valueStream().map(m -> new Model(m.path("id").asText(),
                    m.path("label").asText(), m.path("bytes").asLong(), m.path("installed").asBoolean(),
                    m.path("smaller").asText(null))).toList();
            return new Status(Optional.ofNullable(answer.path("recommended").asText(null)),
                    Reason.valueOf(answer.path("reason").asText()), answer.path("usable").asBoolean(), models);
        });
    }

    public CompletableFuture<Void> download(String model, DoubleConsumer progress) {
        return client.send(request("download", model),
                p -> progress.accept(p.path("done").asDouble() / Math.max(1, p.path("total").asDouble())))
                .thenAccept(answer -> { });
    }

    public CompletableFuture<Void> delete(String model) {
        return client.send(request("delete", model), p -> { }).thenAccept(answer -> { });
    }

    /** @param base the variant to change, or null for a new design */
    public CompletableFuture<Proposal> design(String model, String text, Variant base) {
        ObjectNode request = request("design", model).put("text", text);
        Palette.names().forEach(request.putArray("colors")::add);
        if (base != null) {
            request.set("previous", base.blueprint().toJson());
        }
        return client.send(request, p -> { }).thenCompose(answer -> {
            Blueprint blueprint = Blueprint.parse(answer.path("blueprint"));
            double seconds = answer.path("seconds").asDouble();
            boolean keepSymbol = base != null && base.blueprint().keywords().equals(blueprint.keywords());
            return symbols(model, text, blueprint, keepSymbol ? base.symbol() : null)
                    .thenApply(symbols -> new Proposal(Variant.create(blueprint, symbols), seconds));
        });
    }

    /** Lets the model choose from symbols that exist, so it cannot invent any. */
    private CompletableFuture<List<String>> symbols(String model, String text, Blueprint blueprint, String keep) {
        if (keep != null) {
            return CompletableFuture.completedFuture(List.of(keep));
        }
        List<Entry> found = catalog.search(blueprint.keywords(), CANDIDATES);
        List<Entry> candidates = found.isEmpty() ? catalog.search(FALLBACK, CANDIDATES) : found;
        if (candidates.size() <= 3) {
            return CompletableFuture.completedFuture(candidates.stream().map(Entry::literal).toList());
        }
        ObjectNode request = request("pick", model).put("text", text + " (" + String.join(", ", blueprint.keywords()) + ")")
                .put("count", 3);
        candidates.forEach(c -> request.withArray("candidates").add(c.label()));
        return client.send(request, p -> { }).thenApply(answer -> {
            List<String> picked = new ArrayList<>();
            for (JsonNode pick : answer.path("picks")) {
                if (pick.asInt(-1) >= 0 && pick.asInt() < candidates.size()) {
                    picked.add(candidates.get(pick.asInt()).literal());
                }
            }
            candidates.stream().map(Entry::literal).filter(l -> !picked.contains(l)).limit(3).forEach(picked::add);
            return picked;
        });
    }

    private static ObjectNode request(String command, String model) {
        ObjectNode request = NODES.objectNode().put("cmd", command);
        return model == null ? request : request.put("model", model);
    }

    /** Cancels running requests and frees the memory of the model. The service can still be used afterwards. */
    public void stop() {
        client.close();
    }

    @Override
    public void close() {
        stop();
    }
}
