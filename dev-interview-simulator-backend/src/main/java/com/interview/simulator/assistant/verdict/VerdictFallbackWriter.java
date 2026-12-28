package com.interview.simulator.assistant.verdict;

import org.springframework.stereotype.Component;

@Component
public class VerdictFallbackWriter {

    static final String NEW_SENTENCE = "Je ne te connais pas encore. Une simulation, et je te dis si je t'embauche. 😏";

    public String write(VerdictStamp stamp, VerdictFacts facts) {
        String strong = facts.strong();
        String weak = facts.weak();
        return switch (stamp) {
            case NEW -> NEW_SENTENCE;
            case REJECTED -> weak != null
                    ? "Honnêtement, en entretien je te recalerais : " + weak + " te fait trébucher. "
                            + (strong != null ? "Sur " + strong + ", en revanche, il y a une base." : "On reprend les bases.")
                    : "Honnêtement, en entretien je te recalerais. Il te manque encore trop de bases pour convaincre.";
            case ON_THE_FENCE -> weak != null
                    ? (strong != null ? "Tu tiens la route sur " + strong + ", mais" : "Ça se tient, mais")
                            + " sur " + weak + " je te sentirais hésiter. Encore un effort et je signe."
                    : "Tu es en balance : rien de grave, rien d'impressionnant non plus. Montre-moi plus.";
            case HIRED -> strong != null
                    ? "Franchement, je te prendrais. Tu maîtrises " + strong + ", maintenant prouve-moi que ce n'est pas un coup de chance. 😏"
                    : "Franchement, je te prendrais. Maintenant prouve-moi que ce n'est pas un coup de chance. 😏";
        };
    }
}
