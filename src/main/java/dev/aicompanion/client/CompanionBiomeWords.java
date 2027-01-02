package dev.aicompanion.client;

import java.util.List;

import static dev.aicompanion.client.CompanionBuildingCommands.Noun;
import static dev.aicompanion.client.CompanionBuildingCommands.noun;

/**
 * The words for the kinds of biome he leads to («пойдём в пустыню», CompanionBuildingCommands): the whole noun after «в», «на», «к»,
 * as for the buildings. Caves under the ground are not promised: their words go to the model, as does a bare «лес», as do words for
 * one biome of a kind («мангры», «тундра») and «снега», which «найди снега» asks for to hold.
 */
final class CompanionBiomeWords {
    private CompanionBiomeWords() { }

    static final List<Noun> NOUNS = List.of(
            noun("to_biome_snowy", "снеж", "(?:(?:снежн|заснеженн|ледян)(?:ый|ому|ого) биом(?:а|у)?|зимн(?:ий|ему|его) биом(?:а|у)?|биом(?:а|у)? со снегом|снегам)"),
            noun("to_biome_jungle", "джунгл", "(?:джунгл(?:и|ям|ей)|джунглев(?:ый|ому|ого) биом(?:а|у)?|биом(?:а|у)? джунглей)"),
            noun("to_biome_desert", "пустын", "(?:пустын(?:я|ю|е|и|ей)|пустынн(?:ый|ому|ого) биом(?:а|у)?|биом(?:а|у)? пустыни)"),
            noun("to_biome_swamp", "болот", "(?:болот(?:о|у|а|ам)|болотист(?:ый|ому|ого) биом(?:а|у)?)"),
            noun("to_biome_savanna", "саванн", "(?:саванн(?:а|у|е|ы)|биом(?:а|у)? саванны)"),
            noun("to_biome_taiga", "тайг", "(?:тайг(?:а|у|е|и)|(?:таежн|холодн|елов|хвойн)(?:ый|ому|ого) (?:биом|лес)(?:а|у)?)"),
            noun("to_biome_mountains", "горы", "(?:горы|горам|горн(?:ый|ому|ого) биом(?:а|у)?|горную местность)"),
            noun("to_biome_plains", "равнин", "(?:равнин(?:а|у|е|ы|ам)|равнинн(?:ый|ому|ого) биом(?:а|у)?)"),
            noun("to_biome_ocean", "океан", "(?:океан(?:а|у|е)?)"),
            noun("to_biome_ocean", "море", "(?:море|моря|морю)"),
            noun("to_biome_mushroom", "грибн", "(?:грибн(?:ой|ому|ого) (?:биом|остров)(?:а|у)?|грибн(?:ые|ым) (?:поля|полям|острова|островам))"),
            noun("to_biome_cherry", "вишн", "(?:вишнев(?:ая|ую|ой) рощ(?:а|у|е|и)|вишнев(?:ый|ому|ого) (?:биом|лес|сад)(?:а|у)?|сакур(?:ы|ам))"),
            noun("to_biome_dark_forest", "темн", "(?:темн(?:ый|ому|ого) (?:дубов(?:ый|ому|ого) )?лес(?:а|у)?|темную чащу)"),
            noun("to_biome_badlands", "бедленд", "(?:б[еэ]дленд(?:с|са|су|ы|ам)?|мес(?:а|у|е|ы)|бесплодные земли|бесплодным землям)"),
            noun("to_biome_warped", "искажен", "(?:искаженн(?:ый|ому|ого) (?:биом|лес)(?:а|у)?|лес(?:а|у)? эндерменов|бирюзов(?:ый|ому|ого) лес(?:а|у)?)(?: (?:в|во) (?:незере|аду))?"),
            noun("to_biome_hot", "жарк", "(?:жарк(?:ое|ому|ого) мест(?:о|у|а)|жарк(?:ий|ому|ого) биом(?:а|у)?)"));
}
