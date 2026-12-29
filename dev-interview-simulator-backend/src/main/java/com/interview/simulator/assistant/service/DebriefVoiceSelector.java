package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.service.DebriefFallbackWriter.HireVerdict;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
public class DebriefVoiceSelector {

    private static final int VOICE_COUNT = 4;
    private static final long NEXT_SIMULATION_OFFSET = 1;

    public enum Voice {
        CASH("L'avis direct",
                "Il donne son avis cash, en phrases courtes, comme à l'oral."),
        MENTOR("Le senior honnête",
                "Il parle comme un dev senior qui dit la vérité à un collègue, sans enrober."),
        RECIT("Le point de vue du recruteur",
                "Il juge en se mettant à la place du recruteur : « si j'étais ton recruteur… », « si t'étais en face de moi… ». Il juge le niveau, il ne joue pas une scène d'embauche."),
        TRANCHE("Le regard du recruteur",
                "Il dit ce qu'un recruteur penserait de ces réponses, en une phrase sèche, puis il donne la preuve.");

        private final String label;
        private final String description;

        Voice(String label, String description) {
            this.label = label;
            this.description = description;
        }

        public String label() {
            return label;
        }

        public String description() {
            return description;
        }
    }

    public enum Tone {
        SEVERE("Sévère",
                "très peu de bonnes réponses. Dis-lui franchement qu'il n'a pas le niveau et qu'il est loin du compte. "
                        + "Aucune consolation, aucun « c'est bien d'avoir essayé »."),
        FERME("Ferme",
                "pas encore le niveau, il manque des choses importantes. Dis-le clairement et nomme ce qui manque. "
                        + "Ne dis pas « t'as pas le niveau »."),
        MITIGE("Partagé",
                "moitié-moitié, pas encore assez. Dis ce qui tient et ce qui lâche, sans dramatiser. "
                        + "Ne dis jamais que les bases manquent ni « t'as pas le niveau »."),
        EXIGEANT("Exigeant",
                "presque, mais une faiblesse nette le ferait tomber. Dis ce qui tient et ce qui lâche. "
                        + "Ne dis jamais « je te prendrais »."),
        RESPECT_DEFI("Reconnaît, puis défie",
                "reconnais le niveau en une phrase sèche, sans féliciter, puis doute de lui : "
                        + "une fois, ça ne prouve rien.");

        private final String label;
        private final String instruction;

        Tone(String label, String instruction) {
            this.label = label;
            this.instruction = instruction;
        }

        public String label() {
            return label;
        }

        public String instruction() {
            return instruction;
        }
    }

    public Voice select(Long simulationId, Long previousCount) {
        if (previousCount != null) {
            return voiceAt(previousCount + NEXT_SIMULATION_OFFSET);
        }
        return voiceAt(Objects.requireNonNull(simulationId, "simulationId"));
    }

    public Tone toneFor(HireVerdict verdict) {
        return switch (Objects.requireNonNull(verdict, "verdict")) {
            case NO_HIRE -> Tone.SEVERE;
            case NOT_YET -> Tone.FERME;
            case HALFWAY -> Tone.MITIGE;
            case HIRE_WITH_RESERVE -> Tone.EXIGEANT;
            case HIRE -> Tone.RESPECT_DEFI;
        };
    }

    private Voice voiceAt(long index) {
        return Voice.values()[(int) Math.floorMod(index, VOICE_COUNT)];
    }
}
