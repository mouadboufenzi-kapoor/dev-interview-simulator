package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.service.DebriefVoiceSelector.Tone;
import com.interview.simulator.assistant.service.DebriefVoiceSelector.Voice;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
public class DebriefOpenings {

    private static final Map<Voice, Map<Tone, List<String>>> OPENINGS = Map.of(
            Voice.CASH, Map.of(
                    Tone.SEVERE, List.of(
                            "Je ne vais pas tourner autour du pot : là, tu n'es pas prêt pour un entretien.",
                            "Verdict direct : ce score ne passe pas, et tu as encore un long chemin à faire.",
                            "Soyons clairs : en l'état, un recruteur ne te prendrait pas."),
                    Tone.FERME, List.of(
                            "Ce n'est pas encore ça : il te manque trop de bases pour un vrai entretien.",
                            "Tu n'es pas prêt, et je ne vais pas te dire le contraire.",
                            "Le constat est simple : tu as encore pas mal de travail avant de passer un entretien."),
                    Tone.EXIGEANT, List.of(
                            "Je te prendrais, mais ne compte pas sur moi pour passer sur ton point faible.",
                            "Oui, je te prendrais. Avec une réserve que tu vas devoir corriger.",
                            "Tu passes, mais avec une réserve sérieuse : ne l'oublie pas."),
                    Tone.RESPECT_DEFI, List.of(
                            "Là, je n'ai rien à redire. Maintenant, prouve-moi que ce n'est pas un coup de chance.",
                            "Bon résultat. Refais-le une deuxième fois et on pourra vraiment en parler.",
                            "Tu as le niveau sur ce test. Reste à montrer que ce n'est pas un accident.")),
            Voice.MENTOR, Map.of(
                    Tone.SEVERE, List.of(
                            "Je vais être dur parce que c'est utile : tu as encore un long chemin avant de maîtriser ça.",
                            "Tu ne maîtrises pas encore les bases, et il faut que tu l'entendes clairement.",
                            "À ce stade, le travail à faire est encore important, et je vais te dire où il se trouve."),
                    Tone.FERME, List.of(
                            "Il te reste pas mal de travail avant de pouvoir passer un vrai entretien.",
                            "Tu progresses, mais pas assez pour te présenter sereinement à un recruteur.",
                            "Les bases ne sont pas encore assez solides, et c'est là que tu dois concentrer tes efforts."),
                    Tone.EXIGEANT, List.of(
                            "Je te prendrais, mais je ne te lâcherais pas sur ce point tant qu'il ne sera pas corrigé.",
                            "Tu as le niveau, avec une réserve sur laquelle je veux te voir travailler.",
                            "Je te ferais confiance, à condition que tu règles ce point précis."),
                    Tone.RESPECT_DEFI, List.of(
                            "C'est pas mal, hein. Mais je ne suis pas sûr que tu refasses le même score une deuxième fois.",
                            "Tu as montré ce que tu valais. Maintenant, il faut le prouver à nouveau.",
                            "Beau travail. La prochaine étape, c'est de transformer ce résultat en régularité.")),
            Voice.RECIT, Map.of(
                    Tone.SEVERE, List.of(
                            "Si tu étais en face de moi demain, je te dirais que tu n'es pas prêt pour ce poste.",
                            "En vrai entretien, à ce moment-là, le recruteur aurait déjà arrêté de te suivre.",
                            "Imagine-toi demain face à un recruteur : avec ces réponses, le rendez-vous serait compliqué."),
                    Tone.FERME, List.of(
                            "Si tu étais en face de moi demain, je te dirais qu'il te manque encore pas mal de choses avant de passer des entretiens.",
                            "En entretien réel, tu serais encore en difficulté sur les bases.",
                            "Demain, face à un recruteur, il te manquerait encore trop de réponses justes."),
                    Tone.EXIGEANT, List.of(
                            "Si tu étais en face de moi demain, je te prendrais, mais je ne te lâcherais pas sur ce point.",
                            "En vrai entretien, je te donnerais ta chance, avec une réserve bien précise en tête.",
                            "Face à un recruteur demain, tu passerais, mais il faudrait que tu corriges ça rapidement."),
                    Tone.RESPECT_DEFI, List.of(
                            "Si tu étais en face de moi demain, je te prendrais. Mais il faudrait me prouver que c'était bien toi.",
                            "En vrai entretien, tu as le niveau. Reste à montrer que tu tiendrais la distance.",
                            "Demain, face à un recruteur, ce résultat te servirait. À condition de savoir le refaire.")),
            Voice.TRANCHE, Map.of(
                    Tone.SEVERE, List.of(
                            "Verdict : tu n'es pas prêt. Et les réponses de ce test le montrent clairement.",
                            "Je tranche : ce n'est pas suffisant. Le niveau attendu n'est pas là.",
                            "Non, tu ne passerais pas. Il te manque trop de choses sur les bases."),
                    Tone.FERME, List.of(
                            "Je tranche : pas encore. Il te manque encore trop de choses pour un vrai entretien.",
                            "Verdict : tu n'es pas encore prêt. Le chemin à faire est encore trop long.",
                            "Ce n'est pas encore le niveau attendu. Voilà ce que le test montre."),
                    Tone.EXIGEANT, List.of(
                            "Je te prends. Mais avec une réserve, et elle est sérieuse.",
                            "Verdict : je te prendrais, à une condition précise et non négociable.",
                            "Tu passes, avec une réserve. C'est ce point qui fera la différence."),
                    Tone.RESPECT_DEFI, List.of(
                            "Verdict : tu as le niveau. Maintenant, montre que ce n'était pas un jour de chance.",
                            "Je valide ce résultat. La prochaine fois, il faudra le valider une deuxième fois.",
                            "Tu passes. Mais un seul bon score ne prouve rien : il faut le refaire.")));

    public String opening(Voice voice, Tone tone, Long simulationId) {
        List<String> candidates = openings(voice, tone);
        long index = Math.floorMod(Objects.requireNonNull(simulationId, "simulationId"), candidates.size());
        return candidates.get((int) index);
    }

    List<String> openings(Voice voice, Tone tone) {
        return OPENINGS.get(Objects.requireNonNull(voice, "voice"))
                .get(Objects.requireNonNull(tone, "tone"));
    }
}
