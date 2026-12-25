package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.service.DebriefFallbackWriter.HireVerdict;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
public class DebriefVoiceSelector {

    private static final int VOICE_COUNT = 4;
    private static final long NEXT_SIMULATION_OFFSET = 1;

    public enum Voice {
        CASH("Le recruteur cash",
                "Phrases courtes, aucune formule de politesse, verdict dès les premiers mots."),
        MENTOR("Le mentor exigeant",
                "Il parle comme un senior à un junior qu'il veut faire progresser, et il pointe le travail à faire."),
        RECIT("Le recruteur qui se projette",
                "Il se met en situation : « si tu étais en face de moi demain… », ou « en vrai entretien, à ce moment-là… »."),
        TRANCHE("Le juge qui tranche",
                "Il annonce la sentence en une phrase, puis il donne la preuve, sans détour.");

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
        SEVERE("Sévère, cash",
                "dis clairement que le candidat n'est pas prêt et qu'il a encore un long chemin. "
                        + "N'adoucis pas et n'ajoute pas de consolation."),
        FERME("Ferme",
                "il manque encore beaucoup de choses avant un vrai entretien. Sois lucide, sans consoler."),
        EXIGEANT("Exigeant",
                "« Je te prendrais, mais je ne te lâcherais pas sur ce point. » "
                        + "La réserve est au centre du message."),
        RESPECT_DEFI("Respect, puis défi",
                "reconnais le résultat en une phrase, puis mets le candidat au défi de refaire ce score. "
                        + "Ne félicite pas longuement.");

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
            case HIRE_WITH_RESERVE -> Tone.EXIGEANT;
            case HIRE -> Tone.RESPECT_DEFI;
        };
    }

    private Voice voiceAt(long index) {
        return Voice.values()[(int) Math.floorMod(index, VOICE_COUNT)];
    }
}
