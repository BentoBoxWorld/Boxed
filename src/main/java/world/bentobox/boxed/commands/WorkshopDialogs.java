package world.bentobox.boxed.commands;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.ObjIntConsumer;

import org.bukkit.Bukkit;
import org.eclipse.jdt.annotation.Nullable;
import org.bukkit.World.Environment;
import org.bukkit.plugin.Plugin;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput.OptionEntry;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import world.bentobox.bentobox.api.localization.TextVariables;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.util.Util;
import world.bentobox.boxed.Boxed;
import world.bentobox.boxed.areas.Area;
import world.bentobox.boxed.workshop.AreaMaker;
import world.bentobox.boxed.workshop.BiomePlan;
import world.bentobox.boxed.workshop.BiomeStyles;
import world.bentobox.boxed.workshop.Workshop;

/**
 * The dialog boxes of the area workshop. They only collect what the admin wants; the work is
 * done by {@link AdminAreasEditCommand}, which can also be driven by typing.
 *
 * @author tastybento
 */
final class WorkshopDialogs {

    private static final String PREFIX = "boxed.commands.boxadmin.areas.edit.dialog.";
    private static final String SPOTS = "boxed.commands.boxadmin.areas.spots.dialog.";
    private static final String MAKE = "boxed.commands.boxadmin.areas.make.dialog.";
    private static final String AUTO = "boxed.commands.boxadmin.areas.structures.auto.dialog.";
    private static final float AUTO_MOST = 10F;
    private static final String BIOMES = "boxed.commands.boxadmin.areas.biome.auto.dialog.";
    private static final String SIZE = "size";
    private static final String START = "boxed.commands.boxadmin.areas.start.dialog.";
    private static final String CHEST = "chest";
    private static final String FILL = "fill";
    private static final String BLUEPRINT = "boxed.commands.boxadmin.areas.blueprint.dialog.";
    private static final int REASONS_SHOWN = 2;
    private static final String NAME = "name";
    private static final String TITLE = "title";
    private static final String TITLE_NETHER = "title-nether";
    private static final String CANCEL = "cancel";
    private static final String CHECK = "check";
    private static final String BORDER = "border";
    private static final String[] NO_VARIABLES = {};
    private static final String SEED = "seed";
    private static final String STYLE = "style";
    private static final String AREA = "area";
    private static final ClickCallback.Options ONCE = ClickCallback.Options.builder().uses(1)
            .lifetime(Duration.ofMinutes(30)).build();

    private final AdminAreasEditCommand command;

    WorkshopDialogs(AdminAreasEditCommand command) {
        this.command = command;
    }

    private static Component text(User user, String key, String... variables) {
        return user.getTranslationAsComponent(PREFIX + key, variables);
    }

    private ActionButton button(User user, String key, Consumer<DialogResponseView> action) {
        return button(command.getPlugin(), text(user, key), null, action);
    }

    private static ActionButton button(Plugin plugin, Component label, Component tooltip,
            Consumer<DialogResponseView> action) {
        // What a button does is run on the main thread, whichever thread the click arrives on
        ActionButton.Builder builder = ActionButton.builder(label).action(DialogAction.customClick(
                (view, audience) -> Bukkit.getScheduler().runTask(plugin, () -> action.accept(view)), ONCE));
        return tooltip == null ? builder.build() : builder.tooltip(tooltip).build();
    }

    /**
     * Shows the places found so far as numbered buttons. Clicking one makes it the middle of
     * every box and takes the player there.
     * @param plugin plugin to schedule with
     * @param user a player
     * @param workshop the area being worked on
     * @param env dimension whose places are shown
     * @param select what to do with the number of the place that is clicked, counting from 1
     * @param here what to do when the button for the place the player stands is clicked
     * @param border what to do when the border button is clicked
     */
    static void showSpots(Plugin plugin, User user, Workshop workshop, Environment env, IntConsumer select,
            Runnable here, Runnable border) {
        boolean nether = env == Environment.NETHER;
        List<Workshop.Spot> spots = workshop.getSpots(env);
        int[] centre = workshop.getCentre(env);
        List<ActionButton> buttons = new ArrayList<>();
        for (int i = 0; i < spots.size(); i++) {
            Workshop.Spot spot = spots.get(i);
            if (!spot.scored()) {
                continue;
            }
            int number = i + 1;
            boolean picked = workshop.hasCentre(env) && spot.x() == centre[0] && spot.z() == centre[1];
            String[] variables = { TextVariables.NUMBER, String.valueOf(number), TextVariables.XYZ,
                    spot.x() + "," + spot.z(), AdminAreasSpotsCommand.RATING,
                    AdminAreasSpotsCommand.ratingOf(user, spot.score()), "[biome]", spot.biome(),
                    TextVariables.DESCRIPTION, spot.description() };
            buttons.add(button(plugin, user.getTranslationAsComponent(SPOTS + (picked ? "button-picked" : "button"), variables),
                    user.getTranslationAsComponent(SPOTS + "tooltip", variables), view -> select.accept(number)));
        }
        buttons.add(button(plugin, user.getTranslationAsComponent(SPOTS + "here", NO_VARIABLES),
                user.getTranslationAsComponent(SPOTS + "here-tooltip", NO_VARIABLES), view -> here.run()));
        buttons.add(button(plugin, user.getTranslationAsComponent(SPOTS + BORDER, NO_VARIABLES), null, view -> border.run()));
        long waiting = spots.stream().filter(s -> !s.scored()).count();
        String body = "body";
        if (nether) {
            body = "body-nether";
        } else if (waiting > 0) {
            body = "body-looking";
        }
        DialogBase base = DialogBase
                .builder(user.getTranslationAsComponent(SPOTS + (nether ? TITLE_NETHER : TITLE), NO_VARIABLES))
                .canCloseWithEscape(true)
                .body(List.of(DialogBody.plainMessage(user.getTranslationAsComponent(SPOTS + body,
                        TextVariables.NUMBER, String.valueOf(waiting)))))
                .build();
        user.getPlayer().showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons)
                .exitAction(ActionButton.builder(user.getTranslationAsComponent(SPOTS + "close", NO_VARIABLES)).build()).columns(2)
                .build())));
    }

    /**
     * Offers the structures that can be placed automatically, each with a slider for how
     * many, and a button that places them.
     * @param plugin plugin to schedule with
     * @param user a player
     * @param offers what can be placed
     * @param env the dimension they belong in, or null if they are of every dimension
     * @param go what to do with how many of each were asked for, and whether every biome
     *        that has no structure is to be given a small one
     */
    static void showAuto(Plugin plugin, User user, List<AdminAreasStructuresCommand.Offer> offers, Environment env,
            BiConsumer<Map<String, Integer>, Boolean> go) {
        String title = TITLE;
        if (env == Environment.NETHER) {
            title = TITLE_NETHER;
        } else if (env == Environment.THE_END) {
            title = "title-end";
        }
        List<DialogInput> inputs = new ArrayList<>();
        // The End has one biome and nothing small to put on it
        boolean canFill = env != Environment.THE_END;
        if (canFill) {
            inputs.add(DialogInput.bool(FILL, user.getTranslationAsComponent(AUTO + FILL, NO_VARIABLES)).initial(true)
                    .build());
        }
        for (AdminAreasStructuresCommand.Offer offer : offers) {
            String importance = offer.rating().importance().name().toLowerCase(Locale.ENGLISH);
            // Short, so that the whole of it and the number fit on the slider: the colour says
            // what it does for the score, and the body of the dialog says what the colours mean
            Component label = user.getTranslationAsComponent(
                    AUTO + (offer.placed() > 0 ? "label-placed-" : "label-") + importance, "[group]",
                    Util.prettifyText(offer.group().replace("_remnant", "")), "[placed]",
                    String.valueOf(offer.placed()));
            inputs.add(DialogInput.numberRange(key(offer.group()), label, 0F, AUTO_MOST).step(1F).initial(0F)
                    .width(220).build());
        }
        DialogBase base = DialogBase.builder(user.getTranslationAsComponent(AUTO + title, NO_VARIABLES))
                .canCloseWithEscape(true)
                .body(List.of(DialogBody.plainMessage(user.getTranslationAsComponent(AUTO + "body", NO_VARIABLES))))
                .inputs(inputs).build();
        user.getPlayer().showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.confirmation(
                button(plugin, user.getTranslationAsComponent(AUTO + "place", NO_VARIABLES), null, view -> {
                    Map<String, Integer> wanted = new LinkedHashMap<>();
                    for (AdminAreasStructuresCommand.Offer offer : offers) {
                        Float n = view.getFloat(key(offer.group()));
                        if (n != null && n >= 1F) {
                            wanted.put(offer.group(), Math.round(n));
                        }
                    }
                    go.accept(wanted, canFill && Boolean.TRUE.equals(view.getBoolean(FILL)));
                }), ActionButton.builder(user.getTranslationAsComponent(AUTO + CANCEL, NO_VARIABLES)).build()))));
    }

    /**
     * Offers the biomes the box lacks, each with a tick box, and a slider for how big the
     * patches are to be.
     * @param plugin plugin to schedule with
     * @param user a player
     * @param picks the biomes, the ones that matter most first
     * @param go what to do with the biomes that stay ticked and the size
     */
    static void showBiomes(Plugin plugin, User user, List<BiomePlan.Pick> picks, ObjIntConsumer<List<String>> go) {
        List<DialogInput> inputs = new ArrayList<>();
        inputs.add(DialogInput.numberRange(SIZE, user.getTranslationAsComponent(BIOMES + SIZE, NO_VARIABLES),
                BiomePlan.SMALLEST, 96F).step(8F).initial((float) BiomePlan.USUAL).width(220).build());
        for (BiomePlan.Pick pick : picks) {
            // What it is wanted for, without the tab an advancement is on, and not all of a long list
            List<String> reasons = pick.reasons().stream().map(r -> r.substring(r.lastIndexOf('/') + 1)).toList();
            String why = String.join(", ", reasons.subList(0, Math.min(REASONS_SHOWN, reasons.size())))
                    + (reasons.size() > REASONS_SHOWN ? " +" + (reasons.size() - REASONS_SHOWN) : "");
            inputs.add(DialogInput.bool(key(pick.biome()), user.getTranslationAsComponent(BIOMES + "label", "[biome]",
                    Util.prettifyText(pick.biome()), TextVariables.DESCRIPTION, why)).initial(true).build());
        }
        DialogBase base = DialogBase.builder(user.getTranslationAsComponent(BIOMES + TITLE, NO_VARIABLES))
                .canCloseWithEscape(true)
                .body(List.of(DialogBody.plainMessage(user.getTranslationAsComponent(BIOMES + "body",
                        TextVariables.NUMBER, String.valueOf(picks.size())))))
                .inputs(inputs).build();
        user.getPlayer().showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.confirmation(
                button(plugin, user.getTranslationAsComponent(BIOMES + "add", NO_VARIABLES), null, view -> {
                    Float size = view.getFloat(SIZE);
                    go.accept(picks.stream().map(BiomePlan.Pick::biome)
                            .filter(biome -> !Boolean.FALSE.equals(view.getBoolean(key(biome)))).toList(),
                            size == null ? BiomePlan.USUAL : Math.round(size));
                }), ActionButton.builder(user.getTranslationAsComponent(BIOMES + CANCEL, NO_VARIABLES)).build()))));
    }

    /**
     * Shows the blueprints there are as buttons. Clicking one makes it the blueprint new
     * boxes are given in a dimension.
     * @param plugin plugin to schedule with
     * @param user a player
     * @param names names of the blueprints
     * @param current the one new boxes are given now, or null
     * @param env the dimension
     * @param choose what to do with the name that is clicked, or with "show" or "default"
     */
    static void showBlueprints(Plugin plugin, User user, List<String> names, String current, Environment env,
            Consumer<String> choose) {
        List<ActionButton> buttons = new ArrayList<>();
        for (String name : names) {
            buttons.add(button(plugin, user.getTranslationAsComponent(
                    BLUEPRINT + (name.equals(current) ? "button-chosen" : "button"), TextVariables.NAME, name), null,
                    view -> choose.accept(name)));
        }
        buttons.add(button(plugin, user.getTranslationAsComponent(BLUEPRINT + "show", NO_VARIABLES), null,
                view -> choose.accept("show")));
        buttons.add(button(plugin, user.getTranslationAsComponent(BLUEPRINT + "usual", NO_VARIABLES), null,
                view -> choose.accept("default")));
        DialogBase base = DialogBase
                .builder(user.getTranslationAsComponent(BLUEPRINT + (env == Environment.NETHER ? TITLE_NETHER : TITLE),
                        NO_VARIABLES))
                .canCloseWithEscape(true)
                .body(List.of(DialogBody.plainMessage(user.getTranslationAsComponent(BLUEPRINT + "body",
                        TextVariables.NAME, String.valueOf(current), TextVariables.LABEL, user.getTranslation(
                                "boxed.commands.boxadmin.areas.blueprint.label")))))
                .build();
        user.getPlayer().showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons)
                .exitAction(ActionButton.builder(user.getTranslationAsComponent(BLUEPRINT + CANCEL, NO_VARIABLES)).build())
                .columns(2).build())));
    }

    /**
     * Asks whether new boxes are to start where the player stands, and with what.
     * @param plugin plugin to schedule with
     * @param user a player
     * @param current where boxes start now, in words
     * @param go what to do with the answers: chest or not, filled or not
     * @param only what to do if the box is only to start here, with the area's blueprint
     * @param clear what to do if boxes are to start in the middle again
     * @param open what to do to open the starter's chest, or null if there is none
     */
    static void showStart(Plugin plugin, User user, String current, BiConsumer<Boolean, Boolean> go, Runnable only,
            Runnable clear, @Nullable Runnable open) {
        List<DialogInput> inputs = List.of(
                DialogInput.bool(CHEST, user.getTranslationAsComponent(START + CHEST, NO_VARIABLES)).initial(true).build(),
                DialogInput.bool(FILL, user.getTranslationAsComponent(START + FILL, NO_VARIABLES)).initial(true).build());
        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(button(plugin, user.getTranslationAsComponent(START + "go", NO_VARIABLES), null,
                view -> go.accept(!Boolean.FALSE.equals(view.getBoolean(CHEST)),
                        !Boolean.FALSE.equals(view.getBoolean(FILL)))));
        if (open != null) {
            buttons.add(button(plugin, user.getTranslationAsComponent(START + "open", NO_VARIABLES),
                    user.getTranslationAsComponent(START + "open-tooltip", NO_VARIABLES), view -> open.run()));
        }
        buttons.add(button(plugin, user.getTranslationAsComponent(START + "only", NO_VARIABLES),
                user.getTranslationAsComponent(START + "only-tooltip", NO_VARIABLES), view -> only.run()));
        buttons.add(button(plugin, user.getTranslationAsComponent(START + "clear", NO_VARIABLES), null,
                view -> clear.run()));
        DialogBase base = DialogBase.builder(user.getTranslationAsComponent(START + TITLE, NO_VARIABLES))
                .canCloseWithEscape(true)
                .body(List.of(DialogBody.plainMessage(user.getTranslationAsComponent(START + "body",
                        TextVariables.DESCRIPTION, current))))
                .inputs(inputs).build();
        user.getPlayer().showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons)
                .exitAction(ActionButton.builder(user.getTranslationAsComponent(START + CANCEL, NO_VARIABLES)).build())
                .columns(1).build())));
    }

    /**
     * @return a name the game accepts for an input
     */
    private static String key(String group) {
        return group.replaceAll("[^a-z0-9_]", "_");
    }

    private static ActionButton close(User user, String key) {
        return ActionButton.builder(text(user, key)).build();
    }

    /**
     * Asks for the name of the area the workshop is to become.
     * @param plugin plugin to schedule with
     * @param user a player
     * @param workshop the area being worked on
     * @param go what to do with the name
     */
    static void showMakeName(Plugin plugin, User user, Workshop workshop, Consumer<String> go) {
        String area = workshop.getArea();
        String initial = area == null ? "" : area;
        DialogBase base = DialogBase.builder(user.getTranslationAsComponent(MAKE + "name-title", NO_VARIABLES))
                .canCloseWithEscape(true)
                .body(List.of(DialogBody.plainMessage(user.getTranslationAsComponent(MAKE + "name-body", NO_VARIABLES))))
                .inputs(List.of(DialogInput.text(NAME, user.getTranslationAsComponent(MAKE + NAME, NO_VARIABLES))
                        .initial(initial).maxLength(32).build()))
                .build();
        user.getPlayer().showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.confirmation(
                button(plugin, user.getTranslationAsComponent(MAKE + CHECK, NO_VARIABLES), null,
                        view -> go.accept(view.getText(NAME))),
                ActionButton.builder(user.getTranslationAsComponent(MAKE + CANCEL, NO_VARIABLES)).build()))));
    }

    /**
     * Shows how far a box can grow in the land that was copied and asks for the go-ahead.
     * @param plugin plugin to schedule with
     * @param user a player
     * @param prepared the land
     * @param replace true if an area of that name exists and its land will be replaced
     * @param make what to do if the player says yes
     */
    static void showMakeConfirm(Plugin plugin, User user, AreaMaker.Prepared prepared, boolean replace,
            Runnable make) {
        DialogBase base = DialogBase
                .builder(user.getTranslationAsComponent(MAKE + "confirm-title", TextVariables.NAME, prepared.name()))
                .canCloseWithEscape(true)
                .body(List.of(DialogBody.plainMessage(user.getTranslationAsComponent(
                        MAKE + (replace ? "confirm-body-replace" : "confirm-body"), TextVariables.DESCRIPTION,
                        prepared.summary(), TextVariables.NAME, prepared.name()))))
                .build();
        user.getPlayer().showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.confirmation(
                button(plugin, user.getTranslationAsComponent(MAKE + "make", NO_VARIABLES), null, view -> make.run()),
                ActionButton.builder(user.getTranslationAsComponent(MAKE + "not-yet", NO_VARIABLES)).build()))));
    }

    /**
     * Asks what to start work on: a new area or an existing one, the seed and the biome style.
     */
    void showStart(User user) {
        Boxed addon = command.getAddon();
        List<OptionEntry> areas = new ArrayList<>();
        areas.add(OptionEntry.create(AdminAreasEditCommand.NEW, text(user, "new-area"), true));
        for (Area area : addon.getAreas().getAreas()) {
            areas.add(OptionEntry.create(area.id(), Component.text(area.id()), false));
        }
        List<OptionEntry> styles = new ArrayList<>();
        styles.add(OptionEntry.create(AdminAreasEditCommand.SAME, text(user, "same-style"), true));
        for (String style : BiomeStyles.list(addon.getDataFolder())) {
            styles.add(OptionEntry.create(style, Component.text(style), false));
        }
        DialogBase base = DialogBase.builder(text(user, "start-title")).canCloseWithEscape(true)
                .body(List.of(DialogBody.plainMessage(text(user, "start-body"))))
                .inputs(List.of(DialogInput.singleOption(AREA, text(user, AREA), areas).build(),
                        DialogInput.text(SEED, text(user, SEED)).initial("").maxLength(24).build(),
                        DialogInput.singleOption(STYLE, text(user, STYLE), styles).build()))
                .build();
        user.getPlayer().showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.confirmation(
                button(user, "go", view -> command.start(user, view.getText(SEED), view.getText(STYLE),
                        view.getText(AREA))),
                close(user, CANCEL)))));
    }

    /**
     * Shows the area being worked on and everything that can be done with it, in the order
     * it is usually done.
     */
    void showStatus(User user, Workshop workshop) {
        Boxed addon = command.getAddon();
        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(button(user, "go-overworld", view -> command.go(user, Environment.NORMAL)));
        if (addon.getWorkshop().hasDimension(Environment.NETHER)) {
            buttons.add(button(user, "go-nether", view -> command.go(user, Environment.NETHER)));
        }
        if (addon.getWorkshop().hasDimension(Environment.THE_END)) {
            buttons.add(button(user, "go-end", view -> command.go(user, Environment.THE_END)));
        }
        // The buttons work on the dimension the player is in. The End has one place to
        // start and its biomes are its own, so it has neither of those buttons.
        Environment here = addon.getWorkshop().isWorkshopWorld(user.getWorld()) ? user.getWorld().getEnvironment()
                : Environment.NORMAL;
        boolean end = here == Environment.THE_END;
        if (!end) {
            buttons.add(runs(user, "places", "spots"));
        }
        buttons.add(runs(user, CHECK, CHECK));
        if (!end) {
            buttons.add(runs(user, "biomes", "biome auto"));
        }
        buttons.add(runs(user, "structures", "structures auto"));
        buttons.add(runs(user, "start", "start"));
        if (!end) {
            buttons.add(runs(user, "blueprint", "blueprint"));
        }
        buttons.add(runs(user, "save", "make"));
        buttons.add(button(user, "discard", view -> showDiscard(user)));
        int[] centre = workshop.getCentre(Environment.NORMAL);
        List<DialogBody> body = new ArrayList<>();
        body.add(DialogBody.plainMessage(text(user, "status-body", "[seed]", String.valueOf(workshop.getSeed()),
                TextVariables.XYZ, workshop.hasCentre(Environment.NORMAL) ? centre[0] + "," + centre[1] : "-",
                "[areas]", workshop.getMade().isEmpty() ? "-" : String.join(", ", workshop.getMade()))));
        body.add(DialogBody.plainMessage(text(user, "status-here-" + here.name().toLowerCase(Locale.ENGLISH))));
        body.add(DialogBody.plainMessage(text(user, "status-steps")));
        DialogBase base = DialogBase.builder(text(user, "status-title")).canCloseWithEscape(true).body(body).build();
        user.getPlayer().showDialog(Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons).exitAction(close(user, "save-for-later")).columns(2).build())));
    }

    /**
     * @return a button that runs one of the areas commands as the player
     */
    private ActionButton runs(User user, String key, String areasCommand) {
        return button(user, key, view -> Bukkit.dispatchCommand(user.getPlayer(),
                command.getTopLabel() + " areas " + areasCommand));
    }

    private void showDiscard(User user) {
        DialogBase base = DialogBase.builder(text(user, "discard-title")).canCloseWithEscape(true)
                .body(List.of(DialogBody.plainMessage(text(user, "discard-body", "[areas]",
                        String.join(", ", command.<Boxed>getAddon().getWorkshop().get().map(Workshop::getMade)
                                .orElse(List.of())))))).build();
        user.getPlayer().showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.confirmation(
                button(user, "discard", view -> command.discard(user)), close(user, CANCEL)))));
    }
}
