package in.ritesh.aura.service.impl;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.dto.response.ChatChunk;
import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.exception.ChatException;
import in.ritesh.aura.provider.AiProvider;
import in.ritesh.aura.service.ChatService;
import in.ritesh.aura.service.PromptBuilderService;
import in.ritesh.aura.service.language.LanguageDecision.Scope;
import in.ritesh.aura.service.language.UserPreferenceService;
import in.ritesh.aura.service.memory.ChatCompletedEvent;
import in.ritesh.aura.service.memory.MemoryContext;
import in.ritesh.aura.service.memory.MemoryContext.Status;
import in.ritesh.aura.service.web.WebContext;
import in.ritesh.aura.service.web.WebReaderService;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

@Service
public class DefaultChatService implements ChatService {
    private static final Pattern GREETING = Pattern.compile(
            "^(?:hi+|hii+|he+y+|hello+|hlo+|yo+|hola|namaste|namaskar|नमस्ते|नमस्कार|हाय|हेलो)(?:\\s+(?:aura(?:\\s+ai)?|bhai|bro|friend))?$");
    private static final Pattern TIME_GREETING = Pattern.compile(
            "^good\\s+(morning|afternoon|evening)(?:\\s+(?:aura(?:\\s+ai)?|bhai|bro|friend))?$");
    private static final Pattern CHECK_IN = Pattern.compile(
            "^(?:how are you(?: doing)?|how r u|kaise ho|kya haal(?: hai| hain)?|sup|what'?s up|कैसे हो|क्या हाल(?: है| हैं)?)(?:\\s+(?:aura(?:\\s+ai)?|bhai|bro|friend))?$");
    private static final Pattern THANKS = Pattern.compile(
            "^(?:thanks?(?: you)?(?: so much| a lot)?|thx|ty|shukriya|dhanyavaad|dhanyawad)(?:\\s+aura(?:\\s+ai)?)?$");
    private static final Pattern BYE = Pattern.compile(
            "^(?:bye+|good\\s?bye|see ya|see you(?: later)?|good night|gn|tata|alvida)(?:\\s+aura(?:\\s+ai)?)?$");
    private static final Pattern IDENTITY = Pattern.compile(
            "^(?:who are you|what(?:'s|s| is) your name|introduce yourself|tell me about yourself|who (?:made|built|created|developed) you|tum kaun ho|aap kaun ho|(?:tumhara|aapka) naam kya hai|(?:tumhe|aapko)?\\s*kisne banaya|तुम कौन हो|आप कौन हो|किसने बनाया)(?:\\s+aura(?:\\s+ai)?)?$");
    private static final Pattern CAPABILITIES = Pattern.compile(
            "^(?:what can you do|how can you help(?: me)?|what do you do|help|kya kar sakte ho|(?:aap|tum) kya kar sakte ho|आप क्या कर सकते हो|तुम क्या कर सकते हो)(?:\\s+aura(?:\\s+ai)?)?$");
    private static final Pattern ACK = Pattern.compile(
            "^(?:ok+|okay+|k|cool|nice|great|awesome|got it|understood|theek hai|thik hai|badhiya|badiya|sahi hai)$");
    private static final Pattern DECLINE = Pattern.compile(
            "^(?:no+|nope|nah+|nothing(?: much)?|not really|nahi|nhi|kuch nahi|नहीं|कुछ नहीं)$");
    private static final Pattern AFFIRM_OPENER = Pattern.compile(
            "^(?:yes+|yeah+|yep|yup|sure|haan+|haa+|hanji|हाँ|जी)$");
    private static final Pattern HINGLISH_HINT = Pattern.compile(
            "\\b(?:namaste|namaskar|kaise ho|kya haal|shukriya|dhanyavaad|dhanyawad|alvida|bhai|tum|aap|kaun|tumhara|aapka|tumhe|aapko|kisne|banaya|kya|kar|sakte|theek|thik|badhiya|badiya|sahi|nahi|nhi|kuch|haan|haa|hanji)\\b");
    private static final Pattern HINDI_HINT = Pattern.compile("[\\u0900-\\u097F]");

    private static final ReplyPool GREETING_POOL = new ReplyPool(
            List.of(
                    "Hey! What's on your mind today?",
                    "Hi there! Ready when you are. What are we working on?",
                    "Hello! Drop a question, bug, or idea and let's dive in.",
                    "Hey! Need help coding, brainstorming, or breaking down a topic?",
                    "Yo! What should we build, debug, or figure out today?",
                    "Hi! Fresh tab, zero clutter. What's the plan?"),
            List.of(
                    "Hey! Batao aaj kis cheez par kaam karein?",
                    "Hello! Koi coding bug, concept, ya naya idea discuss karna hai?",
                    "Hi! Ready hoon, apna sawaal ya task bhejo.",
                    "Hey! Padhai, code, ya planning, kis mein help chahiye aaj?",
                    "Haanji! Kya banana ya solve karna hai abhi?",
                    "Hello ji! Bolo kya scene hai aaj ka?"),
            List.of(
                    "नमस्ते! बताइए आज किस विषय पर बात करें?",
                    "हेलो! कोई सवाल, कोड या आइडिया हो तो बताइए।",
                    "नमस्कार! आज मैं आपकी किस काम में मदद कर सकता हूँ?",
                    "हाय! बताइए, आज क्या सीखना या बनाना है?"));

    private static final ReplyPool CHECK_IN_POOL = new ReplyPool(
            List.of(
                    "Doing great and running locally at full speed! What's on your list today?",
                    "All good on my end! What are you working on?",
                    "Running smooth and ready to help. How's your day going?"),
            List.of(
                    "Main bilkul badhiya hoon! Tum batao, aaj kya plan hai?",
                    "Sab mast chal raha hai! Koi naya sawaal ya project hai aaj?",
                    "Ekdam first class! Bolo aaj kis cheez mein lagna hai?"),
            List.of(
                    "मैं बिल्कुल ठीक हूँ! बताइए आज क्या काम या सवाल है?",
                    "सब बढ़िया चल रहा है! आज मैं आपकी क्या मदद कर सकता हूँ?"));

    private static final ReplyPool THANKS_POOL = new ReplyPool(
            List.of(
                    "Anytime! Let me know if anything else comes up.",
                    "You got it! Ping me whenever you need another hand.",
                    "Glad that helped! What's next on the list?",
                    "Happy to help! Back whenever you're ready."),
            List.of(
                    "Are koi baat nahi! Aur kuch poochhna ho toh batao.",
                    "Always welcome! Agla task ho toh bolna.",
                    "Badhiya! Kaam ban gaya toh maze karo, warna main yahin hoon.",
                    "Khushi hui madad karke! Next kya karna hai?"),
            List.of(
                    "कोई बात नहीं! कोई और सवाल हो तो ज़रूर पूछिए।",
                    "आपका स्वागत है! आगे कोई मदद चाहिए तो बताइए।"));

    private static final ReplyPool BYE_POOL = new ReplyPool(
            List.of(
                    "Catch you later! Have a great one.",
                    "See you soon! Good luck with everything.",
                    "Bye! Come back anytime you want to build or brainstorm.",
                    "Take care! Talk soon."),
            List.of(
                    "Chalo phir milte hain! Take care.",
                    "Bye! Jab bhi kuch banana ya poochna ho, ping kar dena.",
                    "Alvida! Aaj ke liye all the best.",
                    "Milte hain agle session mein!"),
            List.of(
                    "अलविदा! फिर मिलते हैं, अपना ध्यान रखिए।",
                    "ठीक है, फिर बात होगी! शुभकामनाएँ।"));

    private static final ReplyPool IDENTITY_POOL = new ReplyPool(
            List.of(
                    "I'm AURA AI, a personal AI assistant designed and developed by Ritesh Kumar. What should we tackle?",
                    "AURA AI here, built by Ritesh Kumar to run privately with your local models. How can I help?",
                    "I'm AURA AI (crafted by Ritesh Kumar) for fast local chat, code, and study workflows. Ask away!"),
            List.of(
                    "Main AURA AI hoon, Ritesh Kumar ka banaya hua personal AI assistant. Batao aaj kis topic par kaam karein?",
                    "AURA AI bol raha hoon! Mujhe Ritesh Kumar ne local models aur private memory ke liye banaya hai. Kya help karoon?",
                    "Main aapka local personal assistant AURA AI hoon, developed by Ritesh Kumar. Bolo kya poochna hai?"),
            List.of(
                    "मैं AURA AI हूँ, जिसे रितेश कुमार ने बनाया है। बताइए आज मैं आपकी क्या मदद कर सकता हूँ?",
                    "मैं आपका लोकल पर्सनल असिस्टेंट AURA AI हूँ (निर्माता: रितेश कुमार)। अपना सवाल पूछिए!"));

    private static final ReplyPool CAPABILITIES_POOL = new ReplyPool(
            List.of(
                    "I can help with coding, debugging, clean explanations, comparisons, study checklists, and Mermaid diagrams. What would you like to start with?",
                    "Ask me to explain concepts, debug code, compare tools in tables, build study roadmaps, or draw flowcharts.",
                    "From quick code fixes and architecture breakdowns to checklists and diagrams, I've got you covered. Drop a prompt!"),
            List.of(
                    "Main coding, debugging, concepts samjhana, comparison tables, study checklists aur diagrams mein madad kar sakta hoon. Apna sawaal poocho!",
                    "Code likhna ho, bug fix karna ho, topic samajhna ho ya flowchart banana ho, sab ho jayega. Bolo kis se start karein?",
                    "Aap mujhse coding, system design, study roadmap checklists, ya koi bhi concept clear karwa sakte ho."),
            List.of(
                    "मैं कोडिंग, डिबगिंग, कॉन्सेप्ट समझाने, तुलना, चेकलिस्ट और डायग्राम बनाने में मदद कर सकता हूँ। अपना सवाल पूछिए!",
                    "आप मुझसे कोड, डिबगिंग, अध्ययन योजना या डायग्राम बनवा सकते हैं। बताइए क्या शुरू करें?"));

    private static final ReplyPool ACK_POOL = new ReplyPool(
            List.of(
                    "Got it! What's next?",
                    "Sounds good. Ready whenever you are!",
                    "Nice! Drop your next prompt whenever you're set.",
                    "Cool, let me know what you want to explore next."),
            List.of(
                    "Badhiya! Agla sawaal ya task batao.",
                    "Theek hai! Jab next cheez poochhni ho bhej dena.",
                    "Sahi hai! Aage kya karna hai bolo.",
                    "Done! Next prompt ke liye ready hoon."),
            List.of(
                    "ठीक है! अगला सवाल बताइए।",
                    "बढ़िया! आगे क्या करना है बताइए।"));

    private static final ReplyPool DECLINE_POOL = new ReplyPool(
            List.of(
                    "No problem at all! Ping me whenever something pops up, or ask for a quick idea anytime.",
                    "All good! Just drop a question, code snippet, or random topic whenever you feel like it.",
                    "Fair enough! No rush. I'm right here if you want to brainstorm or learn something later."),
            List.of(
                    "Koi baat nahi! Jab kuch poochna ho ya bas randomly kuch explore karna ho toh bata dena.",
                    "Chill hai! Jab mood bane tab koi bhi sawaal, code, ya topic bhej dena.",
                    "Theek hai bhai! Main yahin hoon, jab bhi zaroorat pade ping kar dena."),
            List.of(
                    "कोई बात नहीं! जब भी कुछ पूछना हो या किसी टॉपिक पर बात करनी हो, बता दीजिएगा।",
                    "ठीक है! जब मन करे तब कोई भी सवाल पूछ सकते हैं।"));

    private static final ReplyPool AFFIRM_POOL = new ReplyPool(
            List.of(
                    "Awesome! Drop your question, code, or topic and let's dive right in.",
                    "Great! Tell me what we're working on today."),
            List.of(
                    "Badhiya! Apna sawaal, code, ya topic bhejo, shuru karte hain.",
                    "Mast! Batao kis cheez se start karein?"),
            List.of(
                    "बढ़िया! अपना सवाल या टॉपिक बताइए, शुरू करते हैं।",
                    "बहुत अच्छे! बताइए आज किस विषय पर काम करना है?"));

    private final AiProvider provider;
    private final ApplicationEventPublisher events;
    private final PromptBuilderService prompts;
    private final UserPreferenceService preferences;
    private final Optional<WebReaderService> webReader;
    private final boolean fastGreetings;
    private final ConcurrentHashMap<UUID, Sinks.One<Boolean>> active = new ConcurrentHashMap<>();

    public DefaultChatService(AiProvider provider, ApplicationEventPublisher events,
                              PromptBuilderService prompts, UserPreferenceService preferences) {
        this(provider, events, prompts, preferences, false);
    }

    public DefaultChatService(AiProvider provider, ApplicationEventPublisher events,
                              PromptBuilderService prompts, UserPreferenceService preferences,
                              boolean fastGreetings) {
        this(provider, events, prompts, preferences, Optional.empty(), fastGreetings);
    }

    @Autowired
    public DefaultChatService(AiProvider provider, ApplicationEventPublisher events,
                              PromptBuilderService prompts, UserPreferenceService preferences,
                              Optional<WebReaderService> webReader,
                              @Value("${aura.chat.fast-greetings:true}") boolean fastGreetings) {
        this.preferences = preferences;
        this.provider = provider;
        this.events = events;
        this.prompts = prompts;
        this.webReader = webReader == null ? Optional.empty() : webReader;
        this.fastGreetings = fastGreetings;
    }

    @Override
    public boolean isBusy() {
        return !active.isEmpty();
    }

    @Override
    public Flux<ChatChunk> stream(ChatRequest input) {
        var stop = Sinks.<Boolean>one();
        String selected = input.getExtractionModel();
        String model = selected == null || selected.isBlank() ? input.getModel() : selected;
        var completed = new ChatCompletedEvent(input.getId(), input.getMessage(), model);
        if (active.putIfAbsent(input.getId(), stop) != null) throw new ChatException(ChatException.Reason.DUPLICATE_ID);
        return Flux.defer(() -> {
            if (!provider.supports(input.getModel())) {
                return Flux.just(new ChatChunk("error", "Choose an installed local chat model."));
            }
            var language = preferences.resolve(input);
            if (fastGreetings && language.getScope() == Scope.NONE) {
                String quick = fastReply(input, language.getReply());
                if (quick != null) {
                    return Flux.just(
                            new ChatChunk("token", quick),
                            ChatChunk.complete(MemoryContext.empty(Status.OFF), language.getConversation(), null));
                }
            }
            Mono<WebContext> webMono = Mono.fromCallable(() -> !input.isWebAccessEnabled()
                            ? WebContext.empty(WebContext.Status.OFF)
                            : webReader.map(reader -> reader.prepare(input))
                                    .orElseGet(() -> WebContext.empty(WebContext.Status.NONE)))
                    .subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic());
            return Mono.zip(prompts.context(input), webMono).flatMapMany(pair -> {
                var context = pair.getT1();
                var webContext = pair.getT2();
                Flux<String> tokens = input.isWebAccessEnabled()
                        ? provider.generate(input, context, webContext, language.getReply())
                        : provider.generate(input, context, language.getReply());
                return tokens
                        .filter(text -> !text.isEmpty()).map(text -> new ChatChunk("token", text))
                        .switchIfEmpty(Flux.error(new IllegalStateException("Empty response")))
                        .concatWith(Mono.fromCallable(() -> ChatChunk.complete(context, webContext, language.getConversation(),
                                        preferences.finish(language, input.isTemporary())))
                                .subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic()))
                        .doOnNext(chunk -> {
                            if (!input.isTemporary() && input.isExtractionEnabled()
                                    && language.getScope() == Scope.NONE && "complete".equals(chunk.getType())) {
                                try {
                                    events.publishEvent(completed);
                                } catch (RuntimeException failure) {
                                    LoggerFactory.getLogger(DefaultChatService.class).warn("Memory event could not be dispatched");
                                }
                            }
                        });
            });
        }).subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic())
          .timeout(Duration.ofSeconds(110))
          .onErrorReturn(new ChatChunk("error", "Generation failed. Check Ollama and retry."))
          .takeUntilOther(stop.asMono())
          .doFinally(signal -> active.remove(input.getId(), stop));
    }

    private static String fastReply(ChatRequest input, ResponseLanguage language) {
        String message = input.getMessage();
        if (message == null || message.length() > 60) return null;
        String clean = message.strip().toLowerCase(Locale.ROOT).replaceAll("[!.,?।~]+$", "").strip();
        if (clean.isEmpty()) return null;
        int turns = input.getHistory() == null ? 0 : input.getHistory().size();

        ResponseLanguage target = language;
        if (target == ResponseLanguage.AUTO || target == ResponseLanguage.DEFAULT) {
            if (HINDI_HINT.matcher(clean).find()) target = ResponseLanguage.HINDI;
            else if (HINGLISH_HINT.matcher(clean).find()) target = ResponseLanguage.HINGLISH;
            else target = ResponseLanguage.ENGLISH;
        }

        Matcher timeMatch = TIME_GREETING.matcher(clean);
        if (timeMatch.matches()) {
            String period = timeMatch.group(1);
            return switch (target) {
                case HINGLISH -> "Good " + period + "! Batao aaj kya plan hai?";
                case HINDI -> "शुभ दिन! बताइए आज किस विषय पर मदद चाहिए?";
                default -> "Good " + period + "! What are we building or exploring today?";
            };
        }
        if (CHECK_IN.matcher(clean).matches()) return CHECK_IN_POOL.next(target);
        if (GREETING.matcher(clean).matches()) return GREETING_POOL.next(target);
        if (THANKS.matcher(clean).matches()) return THANKS_POOL.next(target);
        if (BYE.matcher(clean).matches()) return BYE_POOL.next(target);
        if (IDENTITY.matcher(clean).matches()) return IDENTITY_POOL.next(target);
        if (CAPABILITIES.matcher(clean).matches()) return CAPABILITIES_POOL.next(target);
        if (ACK.matcher(clean).matches()) return ACK_POOL.next(target);
        if (turns <= 1 && DECLINE.matcher(clean).matches()) return DECLINE_POOL.next(target);
        if (turns <= 1 && AFFIRM_OPENER.matcher(clean).matches()) return AFFIRM_POOL.next(target);
        return null;
    }

    private record ReplyPool(AtomicInteger last, List<String> en, List<String> hiRo, List<String> hi) {
        ReplyPool(List<String> en, List<String> hiRo, List<String> hi) {
            this(new AtomicInteger(-1), en, hiRo, hi);
        }

        String next(ResponseLanguage target) {
            List<String> options = switch (target) {
                case HINGLISH -> hiRo.isEmpty() ? en : hiRo;
                case HINDI -> hi.isEmpty() ? en : hi;
                default -> en;
            };
            int size = options.size();
            if (size <= 1) return options.getFirst();
            int index = last.updateAndGet(prev -> {
                var rng = ThreadLocalRandom.current();
                return prev < 0 ? rng.nextInt(size) : (prev + rng.nextInt(1, size)) % size;
            });
            return options.get(index);
        }
    }

    @Override
    public void stop(UUID id) {
        var signal = active.get(id);
        if (signal != null) signal.tryEmitValue(true);
    }
}
