package com.instantpay.core.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.internet.MimeUtility;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Cliente da API HTTP do MailHog usado nos testes de integração.
 *
 * <p>Permite validar o destinatário real e o corpo dos e-mails de notificação
 * enviados pelo consumer (e não apenas que a chamada ao SMTP não quebrou).
 */
class MailHogClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final String baseUrl;
    private final HttpClient httpClient;

    MailHogClient(String host, int port) {
        this.baseUrl = "http://" + host + ":" + port;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /**
     * Remove todas as mensagens capturadas.
     */
    void deleteAll() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/v1/messages"))
                    .DELETE()
                    .timeout(Duration.ofSeconds(5))
                    .build();
            httpClient.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao limpar mensagens do MailHog", e);
        }
    }

    /**
     * Retorna todas as mensagens capturadas.
     */
    List<Mail> messages() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/v2/messages"))
                    .GET()
                    .timeout(Duration.ofSeconds(5))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("MailHog API respondeu " + response.statusCode());
            }

            JsonNode items = MAPPER.readTree(response.body()).path("items");
            List<Mail> mails = new ArrayList<>();
            for (JsonNode item : items) {
                mails.add(parse(item));
            }
            return mails;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao consultar mensagens do MailHog", e);
        }
    }

    private Mail parse(JsonNode item) {
        JsonNode content = item.path("Content");
        JsonNode headers = content.path("Headers");
        JsonNode raw = item.path("Raw");

        List<String> to = readAddresses(headers.path("To"), raw.path("To"));
        List<String> subject = readAddresses(headers.path("Subject"), raw.path("Subject"))
                .stream()
                .map(MailHogClient::decodeMimeText)
                .toList();

        String body = decodeBody(content, raw);

        return new Mail(
                to,
                subject.isEmpty() ? List.of("") : subject,
                body
        );
    }

    /**
     * O MailHog entrega o assunto como "encoded-word" MIME
     * (ex.: {@code =?UTF-8?Q?Transfer=C3=AAncia?=}); decodifica para texto puro.
     */
    private static String decodeMimeText(String value) {
        try {
            return MimeUtility.decodeText(value);
        } catch (Exception e) {
            return value;
        }
    }

    /**
     * Decodifica o corpo conforme o Content-Transfer-Encoding (quoted-printable ou base64).
     */
    private String decodeBody(JsonNode content, JsonNode raw) {
        String encoding = firstText(content.path("Headers").path("Content-Transfer-Encoding"));
        String body = content.path("Body").asText(raw.path("Data").asText(""));

        if (encoding.equalsIgnoreCase("quoted-printable")) {
            return decodeQuotedPrintable(body);
        }
        if (encoding.equalsIgnoreCase("base64")) {
            try {
                return new String(Base64.getMimeDecoder().decode(body), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                return body;
            }
        }
        return body;
    }

    /**
     * Primeiro valor textual de um nó JSON (o MailHog devolve headers como array).
     */
    private static String firstText(JsonNode node) {
        if (node.isArray()) {
            return node.isEmpty() ? "" : node.get(0).asText("");
        }
        return node.asText("");
    }

    /**
     * Decodifica quoted-printable ({@code =XX} e soft line breaks {@code =\r\n}).
     */
    private String decodeQuotedPrintable(String value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '=') {
                out.write(c);
                continue;
            }
            if (i + 2 < value.length() && value.charAt(i + 1) == '\r' && value.charAt(i + 2) == '\n') {
                i += 2;
                continue;
            }
            if (i + 1 < value.length() && value.charAt(i + 1) == '\n') {
                i += 1;
                continue;
            }
            if (i + 2 < value.length()) {
                try {
                    out.write(Integer.parseInt(value.substring(i + 1, i + 3), 16));
                    i += 2;
                    continue;
                } catch (NumberFormatException ignored) {
                    // mantém o caractere literal
                }
            }
            out.write(c);
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private List<String> readAddresses(JsonNode primary, JsonNode fallback) {
        JsonNode node = primary.isMissingNode() || primary.isNull() ? fallback : primary;
        List<String> values = new ArrayList<>();
        if (node.isArray()) {
            node.forEach(item -> values.add(item.asText()));
        } else if (!node.isMissingNode() && !node.isNull()) {
            for (String part : node.asText().split(",")) {
                values.add(part.trim());
            }
        }
        return values;
    }

    /**
     * Mensagem de e-mail capturada pelo MailHog.
     *
     * @param to      destinatários
     * @param subject assunto (lista com um único elemento)
     * @param body    corpo bruto (MIME)
     */
    record Mail(List<String> to, List<String> subject, String body) {

        boolean addressedTo(String email) {
            return to.stream().anyMatch(address -> address.contains(email));
        }

        boolean hasSubject(String text) {
            return subject.stream().anyMatch(value -> value.contains(text));
        }
    }
}
