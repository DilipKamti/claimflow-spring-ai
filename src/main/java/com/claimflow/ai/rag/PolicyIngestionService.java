package com.claimflow.ai.rag;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

@Service
public class PolicyIngestionService {

    private final VectorStore vectorStore;
    private final TokenTextSplitter textSplitter;

    public PolicyIngestionService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
        this.textSplitter = TokenTextSplitter.builder()
                .withChunkSize(350)
                .withMinChunkSizeChars(120)
                .withMinChunkLengthToEmbed(5)
                .withMaxNumChunks(1000)
                .withKeepSeparator(true)
                .build();
    }

    public int ingestPolicy(Resource resource, String policyCode, String category) throws IOException {
        String content = resource.getContentAsString(StandardCharsets.UTF_8);
        Document rawDoc = new Document(content, Map.of(
                "policyCode", policyCode,
                "category", category,
                "sourceFile", resource.getFilename() != null ? resource.getFilename() : policyCode
        ));
        List<Document> chunks = textSplitter.apply(List.of(rawDoc));
        vectorStore.add(chunks);
        return chunks.size();
    }
}
