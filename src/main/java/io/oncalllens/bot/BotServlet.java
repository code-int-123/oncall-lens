package io.oncalllens.bot;

import io.oncalllens.json.Jsons;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class BotServlet extends HttpServlet {
    private final IncidentBot bot;

    public BotServlet(IncidentBot bot) {
        this.bot = bot;
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        String body = new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        try {
            JsonNode node = body.isBlank() ? Jsons.parse("{}") : Jsons.parse(body);
            if (path.startsWith("/slack") && "url_verification".equals(Jsons.text(node, "type"))) {
                write(resp, 200, Map.of("challenge", Jsons.text(node, "challenge")));
                return;
            }
            if (path.startsWith("/followup") || path.startsWith("/slack") || path.startsWith("/teams")) {
                String question = Jsons.text(node, "text", Jsons.text(node, "question"));
                String channel = Jsons.text(node, "channel");
                String thread = Jsons.text(node, "thread", Jsons.text(node, "thread_ts"));
                String incidentId = Jsons.text(node, "incidentId");
                if (node.has("event")) {
                    question = Jsons.text(node.get("event"), "text", question);
                    channel = Jsons.text(node.get("event"), "channel", channel);
                    thread = Jsons.text(node.get("event"), "thread_ts",
                            Jsons.text(node.get("event"), "ts", thread));
                    if (incidentId.isBlank()) {
                        incidentId = incidentFromChannel(channel);
                    }
                }
                Map<String, Object> answer = new java.util.LinkedHashMap<>(bot.followUp(
                        incidentId,
                        Jsons.text(node, "service"),
                        question));
                if (!channel.isBlank() || path.startsWith("/slack") || path.startsWith("/teams")) {
                    answer.put("reply", bot.reply(incidentId, channel, thread, String.valueOf(answer.get("answer"))));
                }
                write(resp, 200, answer);
                return;
            }
            if (path.startsWith("/notify")) {
                write(resp, 200, bot.onIncident(
                        Jsons.text(node, "incidentId"),
                        Jsons.text(node, "service"),
                        Jsons.text(node, "title"),
                        Jsons.text(node, "status"),
                        Jsons.text(node, "report")));
                return;
            }
            write(resp, 404, Map.of("error", "not found"));
        } catch (RuntimeException e) {
            write(resp, 400, Map.of("error", e.getMessage()));
        }
    }

    private static String incidentFromChannel(String channel) {
        if (channel == null || channel.isBlank()) {
            return "";
        }
        String name = channel.startsWith("inc-") ? channel.substring(4) : channel;
        return name.toUpperCase();
    }

    private static void write(HttpServletResponse resp, int status, Object body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        resp.getOutputStream().write(Jsons.pretty(body).getBytes(StandardCharsets.UTF_8));
    }
}
