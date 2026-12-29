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
                            "Franchement, t'as pas le niveau. Et là, c'est pas une question de détails.",
                            "Je vais pas enrober. Là, t'es loin du compte.",
                            "Honnêtement, ça tient pas. Les bases sont pas là."),
                    Tone.FERME, List.of(
                            "Pas encore. Il te manque trop de choses pour parler d'un vrai entretien.",
                            "T'as des bouts de réponses, mais pas encore le niveau.",
                            "C'est pas assez solide. Pas encore."),
                    Tone.MITIGE, List.of(
                            "Moitié bon, moitié raté. C'est pas encore assez.",
                            "Ça se joue à pas grand-chose. Mais là, c'est pas encore ça.",
                            "Y a du correct et y a des ratés. Pas encore assez régulier."),
                    Tone.EXIGEANT, List.of(
                            "T'y es presque. Mais presque, en entretien, ça suffit pas.",
                            "Y a du bon. Et y a un trou qui se voit beaucoup trop.",
                            "Le niveau est pas loin. Le problème, c'est que ce qui manque se voit aussi."),
                    Tone.RESPECT_DEFI, List.of(
                            "Là, t'as le niveau, je dis rien. Mais une fois, ça prouve rien.",
                            "Ok, c'est propre. Refais-le, et là je commencerai à y croire.",
                            "Rien à redire sur ce test. On verra si tu tiens la distance.")),
            Voice.MENTOR, Map.of(
                    Tone.SEVERE, List.of(
                            "Je te le dis comme à un collègue. T'as pas encore les bases.",
                            "Écoute, là t'as du boulot. Beaucoup.",
                            "Je préfère te le dire maintenant plutôt qu'un recruteur te le dise à ma place. T'as pas le niveau."),
                    Tone.FERME, List.of(
                            "T'avances, mais t'es pas encore prêt à te faire juger là-dessus.",
                            "Il te manque encore des bases, et ça se voit vite.",
                            "C'est pas mauvais partout. Mais c'est pas encore le niveau."),
                    Tone.MITIGE, List.of(
                            "T'es à mi-chemin. Le reste se travaille.",
                            "C'est pas mauvais, mais c'est pas encore assez stable.",
                            "Une moitié qui tient, une moitié qui lâche. On va bosser la deuxième."),
                    Tone.EXIGEANT, List.of(
                            "T'as le gros du niveau. Il reste un point qui te ferait tomber.",
                            "C'est presque bon. Et le presque, c'est justement ce qu'il faut corriger.",
                            "Sur l'essentiel, ça tient. Sur un point précis, pas du tout."),
                    Tone.RESPECT_DEFI, List.of(
                            "Bon, là je suis d'accord, t'as le niveau sur ce test. Reste à le refaire.",
                            "C'est solide. Maintenant faut que ce soit régulier.",
                            "Pas grand-chose à dire. Sauf qu'un bon score isolé, je m'en méfie toujours.")),
            Voice.RECIT, Map.of(
                    Tone.SEVERE, List.of(
                            "Si j'étais ton recruteur, je t'appellerais même pas.",
                            "Si t'étais en face de moi aujourd'hui, l'entretien s'arrêterait vite.",
                            "Si j'étais ton recruteur, je te trouverais pas prêt du tout."),
                    Tone.FERME, List.of(
                            "Si j'étais ton recruteur, je te trouverais encore fragile.",
                            "Si t'étais en face de moi, je sentirais vite que les bases manquent.",
                            "Si j'étais ton recruteur, je repartirais avec trop de doutes."),
                    Tone.MITIGE, List.of(
                            "Si j'étais ton recruteur, je serais pas encore convaincu.",
                            "Si t'étais en face de moi, j'hésiterais. Et j'aime pas hésiter.",
                            "Si j'étais ton recruteur, je voudrais te revoir avant de me décider."),
                    Tone.EXIGEANT, List.of(
                            "Si j'étais ton recruteur, je serais partagé. Et c'est jamais bon signe.",
                            "Si t'étais en face de moi, je creuserais pile là où t'as lâché.",
                            "Si j'étais ton recruteur, je retiendrais surtout ton point faible."),
                    Tone.RESPECT_DEFI, List.of(
                            "Si j'étais ton recruteur, là j'aurais rien à te reprocher. Une fois.",
                            "Si t'étais en face de moi, tu m'aurais convaincu. Reste à le refaire.",
                            "Si j'étais ton recruteur, je me demanderais juste si c'était un bon jour.")),
            Voice.TRANCHE, Map.of(
                    Tone.SEVERE, List.of(
                            "Un recruteur, avec ces réponses, il t'arrêterait avant la fin.",
                            "Vu d'un recruteur, c'est non. Et sans hésiter.",
                            "Avec ce test, un recruteur te garderait pas."),
                    Tone.FERME, List.of(
                            "Un recruteur te trouverait fragile. Et il aurait raison.",
                            "Vu d'un recruteur, c'est pas encore le niveau.",
                            "En face d'un recruteur, t'aurais du mal à tenir."),
                    Tone.MITIGE, List.of(
                            "Un recruteur serait pas encore convaincu.",
                            "Vu d'un recruteur, c'est moitié-moitié.",
                            "Vu d'un recruteur, t'es pas loin. Mais pas encore."),
                    Tone.EXIGEANT, List.of(
                            "Un recruteur verrait ton potentiel. Et ton trou aussi.",
                            "Vu d'un recruteur, t'es à la limite. Du mauvais côté.",
                            "Un recruteur hésiterait. Et quand il hésite, il creuse."),
                    Tone.RESPECT_DEFI, List.of(
                            "Vu d'un recruteur, t'as le niveau sur ce test. Point.",
                            "Un recruteur serait convaincu. Moi, je veux le voir deux fois.",
                            "Un recruteur serait content. Moi, je te dis de le refaire.")));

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
