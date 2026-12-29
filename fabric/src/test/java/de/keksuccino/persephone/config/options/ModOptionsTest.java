package de.keksuccino.persephone.config.options;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ModOptionsTest {

    @TempDir
    Path directory;

    @Test
    void declaredOptionsGetAddedToTheFileOnTheirOwn() throws IOException {
        this.write("{\"general\": {\"count\": 7, \"removed_option\": true}}");
        TestOptions options = this.load();
        assertEquals(7, options.count.getValue());

        JsonObject general = this.read().getAsJsonObject("general");
        assertEquals(7, general.get("count").getAsInt());
        assertTrue(general.get("removed_option").getAsBoolean());
        assertEquals("text", general.get("text").getAsString());
        assertEquals("LOW", this.read().getAsJsonObject("hud").get("mode").getAsString());
        assertEquals(List.of(options.count, options.text), options.general.getOptions());
        assertEquals(List.of(options.count, options.text, options.mode, options.scale), options.getOptions());
    }

    @Test
    void changesGetSavedRightAway() throws IOException {
        TestOptions options = this.load();

        options.count.setValue(20);
        assertEquals(20, this.read().getAsJsonObject("general").get("count").getAsInt());
        options.count.update(value -> value + 1);
        assertEquals(21, this.read().getAsJsonObject("general").get("count").getAsInt());
        options.count.resetToDefault();
        assertEquals(10, this.read().getAsJsonObject("general").get("count").getAsInt());
        assertFalse(options.hasUnsavedChanges());
    }

    @Test
    void changesOfReadOnlyFilesOnlyApplyUntilTheGameCloses() throws IOException {
        TestOptions options = this.load();
        List<Integer> changes = new ArrayList<>();
        options.count.onChange(changes::add);
        assertTrue(this.file().toFile().setWritable(false));

        options.count.setValue(20);

        assertEquals(20, options.count.getValue());
        assertEquals(List.of(20), changes);
        assertFalse(options.save());
        assertEquals(10, this.load().count.getValue());

        assertTrue(this.file().toFile().setWritable(true));
        options.text.setValue("new");
        assertEquals(20, this.load().count.getValue(), "the next change saves everything that is still missing");
    }

    @Test
    void reloadReadsTheFileAndNotifiesAboutChanges() throws IOException {
        TestOptions options = this.load();
        List<Object> changes = new ArrayList<>();
        options.count.onChange(changes::add);
        options.text.onChange(changes::add);
        options.mode.onChange(changes::add);
        this.write("{\"general\": {\"count\": 20, \"text\": \"edited\"}}");

        assertTrue(options.reload());

        assertEquals(20, options.count.getValue());
        assertEquals("edited", options.text.getValue());
        assertEquals(List.of(20, "edited"), changes);
    }

    @Test
    void limitsApplyToChangesAndToTheFile() throws IOException {
        this.write("{\"general\": {\"count\": 5000, \"text\": \" \"}, \"hud\": {\"mode\": \"HIDDEN\", \"scale\": 0.3}}");
        TestOptions options = this.load();

        assertEquals(100, options.count.getValue());
        assertEquals("text", options.text.getValue());
        assertEquals(Mode.LOW, options.mode.getValue());
        assertEquals(0.3F, options.scale.getValue());
        assertEquals(100, this.read().getAsJsonObject("general").get("count").getAsInt());
        assertEquals("LOW", this.read().getAsJsonObject("hud").get("mode").getAsString());

        assertEquals(1, options.count.setValue(-3).getValue());
        assertEquals("other", options.text.setValue("other").setValue("").getValue());
        assertEquals(Mode.HIGH, options.mode.setValue(Mode.HIGH).setValue(Mode.HIDDEN).getValue());
        assertEquals(1.0F, options.scale.setValue(Float.NaN).getValue() + 0.7F, 0.0001F);
        assertEquals(10, options.count.setValue(null).getValue());
    }

    @Test
    void brokenLimitsNeverStopTheGameFromLoadingItsOptions() throws IOException {
        this.write("{\"value\": \"broken\"}");
        OptionLimits<String> limits = text -> {
            if (text.equals("broken")) throw new IllegalStateException("Broken limits");
            return text;
        };

        assertEquals("fine", this.loadEmpty().define("value", "fine").limits(limits).create().getValue());
    }

    @Test
    void rejectsImpossibleDeclarations() {
        EmptyOptions options = this.loadEmpty();

        assertThrows(IllegalArgumentException.class, () -> options.define("a", 5).range(10, 20).create());
        assertThrows(IllegalArgumentException.class, () -> options.define("b", "text").range("a", "z"));
        assertThrows(IllegalArgumentException.class, () -> options.define("c", 5).allowedValues());
        assertThrows(IllegalArgumentException.class, () -> options.define("d", new Object() { }).create());
        assertThrows(IllegalArgumentException.class, () -> options.option("list", List.of("a")));
        assertThrows(IllegalArgumentException.class, () -> options.section("hud").option("list", List.of("a")));
        options.option("e", 1);
        assertThrows(IllegalArgumentException.class, () -> options.option("e", 2));
        assertEquals(1, options.getOptions().size());
    }

    @Test
    void renamedOptionsKeepTheirValue() throws IOException {
        this.write("{\"oldest\": 1, \"general\": {\"old\": 2}}");
        EmptyOptions options = this.loadEmpty();
        assertEquals(2, options.section("hud").define("new", 0).renamedFrom("general", "old").renamedFrom(null, "oldest").create().getValue());

        assertEquals(2, this.read().getAsJsonObject("hud").get("new").getAsInt());
        assertFalse(this.read().has("general"));
        this.write("{\"old\": 2, \"new\": 3}");
        assertEquals(3, this.loadEmpty().define("new", 0).renamedFrom("old").create().getValue());
    }

    @Test
    void renamedOptionsOnlyTakeOverUsableValuesThatNobodyElseNeeds() throws IOException {
        this.write("{\"a\": 1, \"b\": \"text\", \"c\": 500}");
        EmptyOptions options = this.loadEmpty();
        Option<Integer> a = options.option("a", 0);

        assertEquals(9, options.define("new_a", 9).renamedFrom("a").create().getValue());
        assertEquals(9, options.define("new_b", 9).renamedFrom("b").create().getValue());
        assertEquals(100, options.define("new_c", 9).range(0, 100).renamedFrom("c").create().getValue());

        assertEquals(1, a.getValue());
        assertEquals("text", this.read().get("b").getAsString());
        assertFalse(this.read().has("c"));
    }

    @Test
    void convertsKonkreteFilesWithRenamedAndMovedOptions() throws IOException {
        Path legacyFile = this.directory.resolve("options.txt");
        Files.writeString(legacyFile, "##[customization]\n\nI:count = '42';\nF:hud_scale = '0.5';\n\n\n##[general]\n\nS:text = 'first line\nsecond line';\nB:unknown = 'true';");
        TestOptions options = new TestOptions(this.file(), legacyFile);

        for (TestOptions loaded : List.of(options, this.load())) {
            assertEquals(42, loaded.count.getValue());
            assertEquals(0.5F, loaded.scale.getValue());
            assertEquals("first line\nsecond line", loaded.text.getValue());
        }
        assertTrue(this.read().getAsJsonObject("general").get("unknown").getAsBoolean());
        assertFalse(Files.exists(legacyFile));
    }

    @Test
    void listenersOnlyRunForRealChanges() {
        TestOptions options = this.load();
        List<Integer> changes = new ArrayList<>();
        options.count.onChange(changes::add);

        options.count.setValue(10);
        options.count.setValue(500);
        options.count.setValue(100);
        options.count.remove();
        options.count.resetToDefault();

        assertEquals(List.of(100, 10), changes);
    }

    @Test
    void listenersAlwaysGetChangesInTheRightOrder() {
        Option<Integer> count = this.load().count;
        List<Integer> changes = new ArrayList<>();
        count.onChange(value -> {
            if (value == 1) count.setValue(2);
        });
        count.onChange(changes::add);

        count.setValue(1);

        assertEquals(List.of(1, 2), changes);
    }

    @Test
    void failingListenersDontAffectAnythingElse() {
        TestOptions options = this.load();
        List<Object> changes = new ArrayList<>();
        options.count.onChange(value -> {
            throw new StackOverflowError();
        });
        options.count.onChange(changes::add);
        options.text.onChange(changes::add);

        options.count.setValue(1);
        options.text.setValue("new");

        assertEquals(List.of(1, "new"), changes);
    }

    @Test
    void listenersNeverRunWhileTheOptionsAreLocked() {
        TestOptions options = this.load();
        AtomicBoolean locked = new AtomicBoolean();
        options.count.onChange(value -> locked.compareAndSet(false, Thread.holdsLock(options)));

        options.count.setValue(1).update(value -> value + 1).remove();
        options.reload();

        assertFalse(locked.get());
    }

    @Test
    void removedListenersDontRunAnymore() {
        TestOptions options = this.load();
        List<Runnable> executor = new ArrayList<>();
        List<Integer> changes = new ArrayList<>();
        Option.Listener listener = options.count.onChange(executor::add, changes::add);
        options.count.setValue(1);
        executor.removeFirst().run();
        options.count.setValue(2);

        listener.remove();
        executor.removeFirst().run();
        options.count.setValue(3);

        assertEquals(List.of(1), changes);
        assertTrue(executor.isEmpty());
    }

    @Test
    void changesFromManyThreadsNeverGetLost() throws Exception {
        EmptyOptions options = this.loadEmpty();
        Option<Integer> counter = options.option("counter", 0);
        AtomicInteger lastNotified = new AtomicInteger();
        AtomicInteger notifications = new AtomicInteger();
        counter.onChange(value -> {
            assertTrue(lastNotified.getAndSet(value) < value);
            notifications.incrementAndGet();
        });
        CountDownLatch start = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            threads.add(Thread.ofPlatform().daemon().start(() -> {
                try {
                    start.await();
                } catch (InterruptedException ex) {
                    return;
                }
                for (int change = 0; change < 50; change++) {
                    counter.update(value -> value + 1);
                }
            }));
        }
        start.countDown();
        for (Thread thread : threads) {
            thread.join();
        }

        assertEquals(400, counter.getValue());
        assertEquals(400, lastNotified.get());
        assertEquals(400, notifications.get());
        assertEquals(400, this.read().get("counter").getAsInt());
    }

    private TestOptions load() {
        return new TestOptions(this.file(), null);
    }

    private EmptyOptions loadEmpty() {
        return new EmptyOptions(this.file());
    }

    private Path file() {
        return this.directory.resolve("options.json");
    }

    private void write(String json) throws IOException {
        Files.writeString(this.file(), json);
    }

    private JsonObject read() throws IOException {
        JsonElement json = JsonParser.parseString(Files.readString(this.file()));
        return json.getAsJsonObject();
    }

    private enum Mode {

        LOW,
        HIGH,
        HIDDEN

    }

    private static final class TestOptions extends ModOptions {

        private final OptionSection general = this.section("general");
        private final OptionSection hud = this.section("hud");
        private final Option<Integer> count = this.general.define("count", 10).range(1, 100).create();
        private final Option<String> text = this.general.define("text", "text").limits(value -> value.isBlank() ? null : value).create();
        private final Option<Mode> mode = this.hud.define("mode", Mode.LOW).allowedValues(Mode.LOW, Mode.HIGH).create();
        private final Option<Float> scale = this.hud.define("scale", 1.0F).range(0.0F, 2.0F, 0.5F).renamedFrom("hud_scale").create();

        private TestOptions(Path file, Path legacyFile) {
            super(file, legacyFile);
        }

    }

    private static final class EmptyOptions extends ModOptions {

        private EmptyOptions(Path file) {
            super(file);
        }

    }

}
