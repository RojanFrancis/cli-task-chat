package io.github.rojanfrancis.sitecrawl;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A small robots.txt reader: the rules for our user agent if the file names it, otherwise
 * the rules for "*". The longest matching Allow or Disallow prefix wins, as in RFC 9309.
 * A '*' in a rule matches any run of characters and a trailing '$' anchors the rule to the end
 * of the path, as in RFC 9309.
 */
public class RobotsRules {

    private record Rule(String pattern, Pattern regex, boolean allow) {

        static Rule of(String pattern, boolean allow) {
            boolean anchored = pattern.endsWith("$");
            String body = anchored ? pattern.substring(0, pattern.length() - 1) : pattern;
            StringBuilder regex = new StringBuilder();
            for (String part : body.split("\\*", -1)) {
                if (!regex.isEmpty()) {
                    regex.append(".*");
                }
                regex.append(Pattern.quote(part));
            }
            if (!anchored) {
                regex.append(".*");
            }
            return new Rule(pattern, Pattern.compile(regex.toString(), Pattern.DOTALL), allow);
        }

        boolean matches(String path) {
            return regex.matcher(path).matches();
        }
    }

    private final List<Rule> rules;

    private RobotsRules(List<Rule> rules) {
        this.rules = rules;
    }

    public static RobotsRules allowAll() {
        return new RobotsRules(List.of());
    }

    public static RobotsRules parse(String robotsTxt, String userAgent) {
        String agent = userAgent.toLowerCase(Locale.ROOT);
        List<Rule> specific = new ArrayList<>();
        List<Rule> wildcard = new ArrayList<>();
        List<String> groupAgents = new ArrayList<>();
        boolean lastWasAgent = false;

        for (String rawLine : robotsTxt.split("\\R")) {
            String line = rawLine.replaceAll("#.*", "").trim();
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String key = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();

            if (key.equals("user-agent")) {
                if (!lastWasAgent) {
                    groupAgents.clear();
                }
                groupAgents.add(value.toLowerCase(Locale.ROOT));
                lastWasAgent = true;
                continue;
            }
            lastWasAgent = false;
            if (!key.equals("allow") && !key.equals("disallow")) {
                continue;
            }
            if (value.isEmpty()) {
                continue; // "Disallow:" with no path allows everything
            }
            Rule rule = Rule.of(value, key.equals("allow"));
            for (String g : groupAgents) {
                if (g.equals("*")) {
                    wildcard.add(rule);
                } else if (agent.contains(g)) {
                    specific.add(rule);
                }
            }
        }
        return new RobotsRules(specific.isEmpty() ? wildcard : specific);
    }

    public boolean allows(String path) {
        String p = (path == null || path.isEmpty()) ? "/" : path;
        Rule best = null;
        for (Rule r : rules) {
            if (r.matches(p) && (best == null || r.pattern().length() > best.pattern().length()
                    || (r.pattern().length() == best.pattern().length() && r.allow()))) {
                best = r;
            }
        }
        return best == null || best.allow();
    }
}
