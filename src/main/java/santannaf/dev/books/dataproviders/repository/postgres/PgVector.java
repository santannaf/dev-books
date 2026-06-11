package santannaf.dev.books.dataproviders.repository.postgres;

/**
 * Codec do formato texto do pgvector ({@code "[v1,v2,...]"}): único ponto que sabe gravar
 * ({@code ?::vector}) e ler ({@code embedding::text}) vetores como string.
 */
final class PgVector {

    private PgVector() {
    }

    /** Monta o literal aceito por {@code ?::vector} (ex.: {@code "[0.1,0.2]"}). */
    static String literal(float[] vector) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        return sb.append(']').toString();
    }

    /** Converte o texto de {@code embedding::text} de volta para {@code float[]}; nulo/em branco → null. */
    static float[] parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String body = text.trim();
        if (body.startsWith("[")) {
            body = body.substring(1);
        }
        if (body.endsWith("]")) {
            body = body.substring(0, body.length() - 1);
        }
        if (body.isBlank()) {
            return new float[0];
        }
        String[] parts = body.split(",");
        float[] out = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = Float.parseFloat(parts[i].trim());
        }
        return out;
    }
}
