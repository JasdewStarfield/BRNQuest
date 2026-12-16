package yourscraft.jasdewstarfield.brnquest.network;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import yourscraft.jasdewstarfield.brnquest.data.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class BookTransferBudgetTest {
    @Test void clientAcceptsUnicodeBookWithOriginalByteCountAndRevision() {
        // Align the first surrogate with the last slot in the actual serialized book.
        var id = ResourceLocation.parse("test:unicode");
        var template = new QuestBookDefinition(id, 1, "MARKER", List.of(), List.of(), Map.of());
        int offset = NativeBookJson.encode(template).indexOf("MARKER");
        assertTrue(offset >= 0);
        String title = "x".repeat(BrnQuestNetwork.BOOK_CHUNK_CHARACTERS - offset - 1) + "😀𠀀";
        var book = new QuestBookDefinition(id, 1, title, List.of(), List.of(), Map.of());
        var snapshot = QuestBookSnapshot.of(book);
        var budget = BrnQuestNetwork.bookTransferBudget(snapshot);
        var chunks = BrnQuestNetwork.split(NativeBookJson.encode(book), BrnQuestNetwork.BOOK_CHUNK_CHARACTERS);
        var state = yourscraft.jasdewstarfield.brnquest.client.ClientQuestState.get();
        try {
            assertTrue(state.begin(snapshot.revision(), budget.chunks(), budget.encodedBytes()));
            for (int i = 0; i < chunks.size(); i++) {
                var buffer = io.netty.buffer.Unpooled.buffer();
                try {
                    var packet = new BrnQuestNetwork.BookChunkPayload(snapshot.revision(), i, chunks.get(i));
                    BrnQuestNetwork.BookChunkPayload.CODEC.encode(buffer, packet);
                    var received = BrnQuestNetwork.BookChunkPayload.CODEC.decode(buffer);
                    assertEquals(i == chunks.size() - 1,
                            state.acceptChunk(received.revision(), received.index(), received.data()));
                } finally {
                    buffer.release();
                }
            }
            assertEquals(snapshot.revision(), state.revision());
        } finally {
            state.disconnected();
        }
    }

    @Test void budgetMatchesUtf8BodyAndActualChunkSplitting() {
        var book = new QuestBookDefinition(ResourceLocation.parse("test:budget"), 1, "中文".repeat(20000), List.of(), List.of(), Map.of());
        var snapshot = QuestBookSnapshot.of(book);
        var budget = BrnQuestNetwork.bookTransferBudget(snapshot);
        String json = NativeBookJson.encode(book);
        assertEquals(json.getBytes(StandardCharsets.UTF_8).length, budget.encodedBytes());
        assertEquals(BrnQuestNetwork.split(json, BrnQuestNetwork.BOOK_CHUNK_CHARACTERS).size(), budget.chunks());
        assertTrue(budget.withinLimits());
        assertEquals(budget, BrnQuestNetwork.bookTransferBudget(snapshot));
    }
}
