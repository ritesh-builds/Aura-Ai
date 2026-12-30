package in.ritesh.aura.tool;

import java.net.URI;
import org.springframework.stereotype.Component;

@Component
public class PermissionPolicy {
    public enum Source { CURRENT_MESSAGE, HISTORY, MODEL, REDIRECT }
    public enum Decision { ALLOW, ASK, DENY }

    public Decision evaluate(String tool, boolean webEnabled, Source source, URI target) {
        if (!webEnabled || !"read_webpage".equals(tool) || source == null || target == null
                || target.getHost() == null || target.getRawUserInfo() != null
                || !("https".equalsIgnoreCase(target.getScheme()) || "http".equalsIgnoreCase(target.getScheme()))) {
            return Decision.DENY;
        }
        return switch (source) {
            case CURRENT_MESSAGE -> Decision.ALLOW;
            case HISTORY, MODEL, REDIRECT -> Decision.ASK;
        };
    }
}
