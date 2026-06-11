package santannaf.dev.books.dataproviders.client.http;

import java.util.ArrayList;
import java.util.List;

/** Conversão compartilhada das respostas de embedding: {@code List<Double>} → {@code float[]} validado. */
final class EmbeddingVectors {

    private EmbeddingVectors() {
    }

    /** Converte cada vetor bruto para {@code float[]}, validando a dimensão esperada. */
    static List<float[]> toVectors(List<List<Double>> rawVectors, int expectedDimension) {
        List<float[]> vectors = new ArrayList<>(rawVectors.size());
        for (List<Double> raw : rawVectors) {
            vectors.add(toVector(raw, expectedDimension));
        }
        return vectors;
    }

    private static float[] toVector(List<Double> values, int expectedDimension) {
        float[] out = new float[values.size()];
        for (int i = 0; i < values.size(); i++) {
            out[i] = values.get(i).floatValue();
        }
        if (out.length != expectedDimension) {
            throw new IllegalStateException(
                    "unexpected embedding dimension " + out.length + " (expected " + expectedDimension + ")");
        }
        return out;
    }
}
