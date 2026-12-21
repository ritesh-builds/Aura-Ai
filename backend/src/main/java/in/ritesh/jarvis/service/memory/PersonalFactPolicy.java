package in.ritesh.jarvis.service.memory;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class PersonalFactPolicy implements ExtractionPolicy {
    private static final Pattern PERSONAL = Pattern.compile(
            "(?iu)\\b(my|i|i'm|i’m|i’ve|i'd|mine|remember|mujhe|mujhko|mera|mere|meri|main|maine|"
            + "mujhey|mujko|hum|hamara|hamari|pasand|yaad rakho|always reply|call me)\\b"
            + "|मुझे|मेरा|मेरी|मेरे|मैं|पसंद|याद रख");
    private static final Pattern OPT_OUT = Pattern.compile(
            "(?iu)\\b(don't|don’t|do not|never) (remember|save|store)|\\bforget (this|my)|"
            + "(yaad|save|store) (mat|nahi|nhi)|याद मत");

    @Override
    public boolean shouldExtract(String message) {
        return !MemoryRules.sensitive(message) && !OPT_OUT.matcher(message).find()
                && PERSONAL.matcher(message).find();
    }
}
