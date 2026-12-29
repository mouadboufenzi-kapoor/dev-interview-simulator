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
                    ? "Franchement, t'as pas encore le niveau. " + weak + " te fait tomber à chaque fois. "
                            + (strong != null ? "Sur " + strong + ", par contre, y a une base." : "Faut reprendre les bases.")
                    : "Franchement, t'as pas encore le niveau. Il te manque trop de bases pour convaincre un recruteur.";
            case ON_THE_FENCE -> weak != null
                    ? (strong != null ? "Sur " + strong + ", ça tient. Mais" : "Ça se tient. Mais")
                            + " si j'étais ton recruteur, je te trouverais fragile sur " + weak + "."
                    : "T'es entre les deux. Rien de grave, rien d'impressionnant non plus. Montre-moi plus.";
            case HIRED -> strong != null
                    ? "Là, t'as le niveau, je dis rien. " + strong + ", tu maîtrises. Maintenant prouve-moi que c'est pas un coup de chance. 😏"
                    : "Là, t'as le niveau, je dis rien. Maintenant prouve-moi que c'est pas un coup de chance. 😏";
        };
    }
}
