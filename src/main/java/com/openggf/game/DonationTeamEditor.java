package com.openggf.game;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.launch.DonationPlan.Member;
import com.openggf.game.launch.DonationPlan.SpecialMove;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileStore;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import static com.openggf.game.MenuFeedback.Cue.*;

/** A local draft. Back cancels the team, Done hands it to Game Setup's own save/discard boundary. */
final class DonationTeamEditor {
    private enum Page { TEAM, ADVANCED, GAMEPLAY }
    private enum Action {
        CARDS, CHARACTER, SOURCE, SPECIAL, ADVANCED, GAMEPLAY, DONE,
        SPRITES, MOVES, SOUND, CHARGE, SHIELD, EARLIER, LATER, REMOVE, DEFAULT,
        SPEED, STEERING, SAVE
    }

    private static final List<Action> MAIN = List.of(Action.CARDS, Action.CHARACTER, Action.SOURCE,
            Action.ADVANCED, Action.GAMEPLAY, Action.DONE);
    private static final List<Action> SONIC = List.of(Action.CARDS, Action.CHARACTER, Action.SOURCE,
            Action.SPECIAL, Action.ADVANCED, Action.GAMEPLAY, Action.DONE);
    private static final List<Action> GAMEPLAY = List.of(Action.SPEED, Action.STEERING, Action.SAVE,
            Action.DEFAULT, Action.DONE);
    private final MasterTitleScreen.GameEntry entry;
    private final LaunchProfile original;
    private final LaunchProfileStore store;
    private final Function<String, String> names;
    private final Consumer<LaunchProfile> done;
    private final TeamPortraits portraits;
    private final List<GameId> games;
    private final List<SpecialMove> specialMoves;
    private final DonationPlan initial;
    private DonationPlan plan;
    private Page page = Page.TEAM;
    private InputHandler lastInput;
    private int width = 320;
    private int ticks;
    private int cursor;
    private int slot;
    private int firstCard;
    private boolean addFocused;

    DonationTeamEditor(MasterTitleScreen.GameEntry entry, LaunchProfile original, LaunchProfileStore store,
                       Set<GameId> available, TeamPortraits portraits, Function<String, String> names,
                       Consumer<LaunchProfile> done) {
        this.entry = entry;
        this.original = original;
        this.store = store;
        this.names = names;
        this.done = done;
        this.portraits = portraits;
        initial = DonationPlan.expand(GameId.fromCode(entry.gameId), original);
        plan = initial;
        games = LaunchConfigPanel.STOCK_GAMES.stream()
                .filter(game -> game == plan.host() || available.contains(game)).toList();
        specialMoves = games.contains(GameId.S3K) ? List.of(SpecialMove.values())
                : List.of(SpecialMove.ORIGINAL, SpecialMove.DROP_DASH, SpecialMove.HOMING_ATTACK);
    }

    private Member member() { return plan.members().get(slot); }

    private List<Action> actions() {
        if (page == Page.TEAM) return member().character().equals(CharacterKey.SONIC) ? SONIC : MAIN;
        if (page == Page.GAMEPLAY) return GAMEPLAY;
        var actions = new ArrayList<Action>();
        if (member().character().isBuiltin()) {
            actions.add(Action.SPRITES);
            actions.add(Action.MOVES);
            actions.add(Action.SOUND);
            actions.add(Action.CHARGE);
            if (member().character().equals(CharacterKey.SONIC) && member().specialMove() == SpecialMove.ORIGINAL) {
                actions.add(Action.SHIELD);
            }
        }
        if (slot > 0 && (slot > 1 || !plan.needsHostPatch())) actions.add(Action.EARLIER);
        if (slot + 1 < plan.members().size() && (slot > 0 || !plan.needsHostPatch())) actions.add(Action.LATER);
        if (plan.members().size() > 1) actions.add(Action.REMOVE);
        if (member().character().isBuiltin()) actions.add(Action.DEFAULT);
        actions.add(Action.DONE);
        return actions;
    }

    private List<GameId> sources(CharacterKey key) {
        if (!key.isBuiltin()) return List.of(plan.host());
        return games.stream().filter(game -> DonationPlan.supplies(game, key)
                || game == plan.host() && slot == 0 && store.nativeMainAvailable(entry, key.persisted())).toList();
    }

    private List<CharacterKey> characters() {
        return store.teamChoices(entry).stream().map(CharacterKey::parsePersisted)
                .filter(key -> !sources(key).isEmpty()).toList();
    }

    private List<GameId> choices(Action action) {
        return switch (action) {
            case SPRITES, MOVES, SOURCE -> sources(member().character());
            case SOUND, SHIELD, STEERING -> games;
            case SPEED -> {
                var options = new ArrayList<>(games);
                options.add(options.indexOf(plan.host()) + 1, null); // Automatic, adjacent to the explicit host
                yield options;
            }
            case CHARGE -> member().character().equals(CharacterKey.SONIC) ? games
                    : games.stream().filter(game -> game != GameId.SCD).toList();
            case SAVE -> games.stream().filter(id -> id == plan.host() || id == GameId.S3K).toList();
            default -> List.of();
        };
    }

    private GameId value(Action action) {
        var member = member();
        return switch (action) {
            case SOURCE -> member.source();
            case SPRITES -> member.sprites();
            case MOVES -> member.moves();
            case SOUND -> member.sound();
            case CHARGE -> member.charge();
            case SHIELD -> member.defaultInstaShield();
            case SPEED -> plan.speed();
            case STEERING -> plan.steering();
            case SAVE -> plan.save();
            default -> null;
        };
    }

    private void change(Action action, int direction) {
        var current = member();
        CharacterKey key = current.character();
        if (action == Action.CHARACTER) {
            CharacterKey next = step(characters(), key, direction);
            var choices = sources(next);
            GameId game = choices.contains(current.source()) ? current.source()
                    : choices.contains(plan.host()) ? plan.host() : choices.getFirst();
            if (!next.equals(key)) {
                replace(new Member(next, game));
                if (slot == 0 && !next.isBuiltin()) {
                    var companion = store.defaultSidekick(entry, next);
                    if (companion != null) plan = plan.withMembers(List.of(member(), new Member(companion, plan.host())));
                }
            }
            return;
        }
        if (action == Action.SPECIAL) {
            replace(current.withSpecialMove(step(specialMoves, current.specialMove(), direction)));
            return;
        }
        GameId previous = action == Action.SPEED ? plan.speedOverride() : value(action);
        GameId game = step(choices(action), previous, direction);
        if (game == previous) return;
        switch (action) {
            case SPEED, STEERING, SAVE -> plan = new DonationPlan(plan.host(), plan.members(),
                    action == Action.SPEED ? game : plan.speedOverride(), action == Action.STEERING ? game : plan.steering(),
                    action == Action.SAVE ? game : plan.save());
            case SOURCE -> replace(new Member(key, game).withSpecialMove(current.specialMove()));
            default -> replace(new Member(key, current.source(),
                    action == Action.SPRITES ? game : current.sprites(), action == Action.MOVES ? game : current.moves(),
                    action == Action.SOUND ? game : current.sound(),
                    action == Action.CHARGE || action == Action.MOVES && current.charge() == current.moves()
                            ? game : current.charge(),
                    action == Action.SHIELD || action == Action.MOVES && current.defaultInstaShield() == current.moves()
                            ? game : current.defaultInstaShield(), current.specialMove()));
        }
    }

    private static <T> T step(List<T> options, T current, int direction) {
        if (options.isEmpty()) return current;
        int index = options.indexOf(current);
        return options.get(index < 0 ? 0 : Math.floorMod(index + direction, options.size()));
    }

    private void replace(Member next) {
        var members = new ArrayList<>(plan.members());
        members.set(slot, next);
        var updated = plan.withMembers(members);
        // KiS2 starts solo. Drop only the stock Tails, preserving intentionally mixed teams.
        if (slot == 0 && !plan.needsHostPatch() && updated.needsHostPatch()
                && members.size() == 2 && members.getLast().equals(new Member(CharacterKey.TAILS, plan.host()))) {
            updated = updated.withMembers(List.of(next));
        }
        plan = updated;
    }

    private void add() {
        var members = new ArrayList<>(plan.members());
        GameId game = games.contains(member().source()) ? member().source() : plan.host();
        var key = DonationPlan.supplies(game, CharacterKey.TAILS) ? CharacterKey.TAILS : CharacterKey.SONIC;
        members.add(new Member(key, game));
        plan = plan.withMembers(members);
        slot = members.size() - 1;
        addFocused = false;
        cursor = actions().indexOf(Action.CHARACTER);
    }

    private void editOrder(Action action) {
        var members = new ArrayList<>(plan.members());
        if (action == Action.REMOVE) {
            members.remove(slot);
            slot = Math.min(slot, members.size() - 1);
        } else {
            int other = slot + (action == Action.EARLIER ? -1 : 1);
            Collections.swap(members, slot, other);
            slot = other;
        }
        plan = plan.withMembers(members);
        show(Page.TEAM, Action.CARDS);
    }

    private void show(Page next, Action focus) {
        page = next;
        cursor = focus == null ? 0 : actions().indexOf(focus);
        ticks = 0;
    }

    private void returnToTeam() {
        show(Page.TEAM, page == Page.ADVANCED ? Action.ADVANCED : Action.GAMEPLAY);
    }

    private boolean finish() {
        if (plan.equals(initial)) done.accept(original);
        else if (!games.containsAll(plan.donors())) {
            MenuFeedback.emit(CANCEL);
            return false;
        } else if (canUseNativeTeam()) {
            done.accept(original.withDonations(plan).withDonations(null));
        } else done.accept(original.withDonations(plan));
        MenuFeedback.emit(CONFIRM);
        return true;
    }

    private boolean canUseNativeTeam() {
        if (plan.speedOverride() != null || !plan.donors().isEmpty()
                || plan.members().stream().anyMatch(m -> m.source() != plan.host() || m.customized())) return false;
        // On games with no native followers, even a second native Sonic requires a custom team.
        if (plan.members().size() > 1 && !portraits.preview(plan.host()).supportsSidekick()) return false;
        // Native Data Select chooses its own team. A deliberate roster edit must reach a new slot.
        return plan.host() != GameId.S3K || plan.teamCodes().equals(LaunchProfile.stockFor(entry).teamCodes());
    }

    private void activate(Action action) {
        switch (action) {
            case CARDS -> {
                if (addFocused) add();
                else cursor = actions().indexOf(Action.CHARACTER);
            }
            case ADVANCED -> show(Page.ADVANCED, null);
            case GAMEPLAY -> show(Page.GAMEPLAY, Action.SPEED);
            case EARLIER, LATER, REMOVE -> editOrder(action);
            case DEFAULT -> {
                if (page == Page.GAMEPLAY) {
                    plan = new DonationPlan(plan.host(), plan.members(), null, plan.host(), plan.host());
                } else replace(new Member(member().character(), member().source()));
            }
            case DONE -> returnToTeam();
            default -> change(action, 1);
        }
    }

    private record Box(int x, int y, int width, int height) {
        boolean hit(MenuInput.Pointer pointer) { return pointer.over(x, y, width, height); }
    }

    private int left() { return (width - Math.min(416, width - 24)) / 2; }
    private int span() { return width - 2 * left(); }
    private int visibleCards() { return Math.min(plan.members().size(), Math.max(4, (span() - 58) / 60)); }
    private int cardWidth() { return Math.min(64, (span() - 55) / visibleCards() - 4); }
    private int cardX(int index) {
        int step = cardWidth() + 4;
        return (width - (visibleCards() * step + 28)) / 2 + (index - firstCard) * step;
    }

    private static boolean orderButton(Action action) {
        return action == Action.EARLIER || action == Action.LATER || action == Action.REMOVE;
    }

    private boolean isChoice(Action action) {
        return action == Action.CHARACTER || action == Action.SPECIAL || value(action) != null;
    }

    /** Keep the card strip and action buttons fixed when switching between characters. */
    private Box box(List<Action> actions, int index) {
        Action action = actions.get(index);
        if (page != Page.TEAM) {
            if (action == Action.DEFAULT || action == Action.DONE) {
                boolean pair = actions.contains(Action.DEFAULT);
                int x = pair && action == Action.DONE ? width / 2 + 2 : left();
                return new Box(x, 178, pair ? (span() - 4) / 2 : span(), 23);
            }
            if (orderButton(action)) {
                int first = index;
                while (first > 0 && orderButton(actions.get(first - 1))) first--;
                int last = actions.indexOf(Action.REMOVE);
                int step = (span() + 4) / (last - first + 1);
                return new Box(left() + (index - first) * step, 151, step - 4, 23);
            }
            int pitch = page == Page.GAMEPLAY ? 30 : 23;
            return new Box(left(), 33 + index * pitch, span(), pitch - 1);
        }
        int pitch = actions.contains(Action.SPECIAL) ? 20 : 30;
        return switch (action) {
            case CARDS -> new Box(left(), 30, span(), 71);
            case CHARACTER, SOURCE, SPECIAL -> new Box(left(), 101 + (index - 1) * pitch, span(), pitch);
            case ADVANCED, GAMEPLAY, DONE -> {
                int column = index - actions.indexOf(Action.ADVANCED);
                int step = span() / 3;
                yield new Box(left() + column * step, 179, column == 2 ? span() - 2 * step : step, 23);
            }
            default -> throw new IllegalArgumentException(action.name());
        };
    }

    private void keepVisible() {
        firstCard = Math.clamp(firstCard, Math.max(0, slot + 1 - visibleCards()), slot);
        firstCard = Math.min(firstCard, plan.members().size() - visibleCards());
    }

    private void selectCard(int delta) {
        int count = plan.members().size();
        int next = Math.floorMod((addFocused ? count : slot) + delta, count + 1);
        addFocused = next == count;
        if (!addFocused) slot = next;
    }

    private void clickCards(MenuInput.Pointer pointer) {
        int x = pointer.x();
        addFocused = false;
        if (x < cardX(firstCard)) {
            slot = Math.max(0, firstCard - 1);
        } else if (x >= cardX(firstCard + visibleCards()) + 28) {
            slot = Math.min(plan.members().size() - 1, firstCard + visibleCards());
        } else if (x >= cardX(firstCard + visibleCards())) {
            add();
        } else {
            slot = firstCard + (x - cardX(firstCard)) / (cardWidth() + 4);
        }
    }

    boolean update(InputHandler input, MenuInput.Pointer pointer, boolean quickSave) {
        lastInput = input;
        ticks++;
        if (MenuInput.back(input) || pointer.rightPressed()) {
            MenuFeedback.emit(CANCEL);
            if (page == Page.TEAM) return true;
            returnToTeam();
            return false;
        }
        if (quickSave) return finish();
        var actions = actions();
        int previous = cursor;
        int delta = MenuInput.up(input) ? -1 : MenuInput.down(input) ? 1 : 0;
        if (pointer.inside()) delta -= pointer.wheel();
        cursor = Math.floorMod(cursor + delta, actions.size());
        if (actions.get(cursor) != Action.CARDS) addFocused = false;
        keepVisible();
        int direction = MenuInput.left(input) ? -1 : MenuInput.right(input) ? 1 : 0;
        boolean accept = MenuInput.accept(input);
        if (pointer.leftPressed()) {
            for (int i = 0; i < actions.size(); i++) {
                Action item = actions.get(i);
                if (!box(actions, i).hit(pointer)) continue;
                cursor = i;
                if (item == Action.CARDS) {
                    clickCards(pointer);
                    keepVisible();
                    MenuFeedback.emit(CONFIRM);
                    return false;
                }
                addFocused = false;
                if (isChoice(item)) {
                    direction = pointer.x() < left() + span() * 3 / 4 ? -1 : 1;
                } else accept = true;
                break;
            }
        }
        Action action = actions.get(cursor);
        if (accept) {
            if (action == Action.DONE && page == Page.TEAM) return finish();
            activate(action);
        } else if (direction != 0) {
            if (action == Action.CARDS) selectCard(direction);
            else if (isChoice(action)) change(action, direction);
            else {
                var target = box(actions, cursor);
                int next = Math.floorMod(cursor + direction, actions.size());
                if (box(actions, next).y() == target.y()) cursor = next;
            }
        }
        if (previous != cursor || direction != 0 || accept) {
            cursor = Math.min(cursor, actions().size() - 1);
            ticks = 0;
            keepVisible();
            MenuFeedback.emit(accept ? CONFIRM : NAVIGATE);
        }
        return false;
    }

    static void describeChanges(DonationPlan before, DonationPlan after, List<String> changes) {
        for (int i = 0; i < after.members().size(); i++) {
            var old = i < before.members().size() ? before.members().get(i) : null;
            var member = after.members().get(i);
            String slot = (i + 1) + " · ";
            if (member.character().equals(CharacterKey.SONIC)) {
                var prior = old == null ? SpecialMove.ORIGINAL : old.specialMove();
                if (prior != member.specialMove()) {
                    changes.add(slot + label(Action.SPECIAL));
                    changes.add(moveName(prior) + " -> " + moveName(member.specialMove()));
                }
            }
            if (old == null || !old.character().equals(member.character()) || old.source() != member.source()) continue;
            difference(changes, slot, Action.SPRITES, old.sprites(), member.sprites());
            difference(changes, slot, Action.MOVES, old.moves(), member.moves());
            difference(changes, slot, Action.SOUND, old.sound(), member.sound());
            difference(changes, slot, Action.CHARGE, old.charge(), member.charge());
            difference(changes, slot, Action.SHIELD, old.defaultInstaShield(), member.defaultInstaShield());
        }
        difference(changes, "", Action.SPEED, before.speedOverride(), after.speedOverride());
        difference(changes, "", Action.STEERING, before.steering(), after.steering());
        difference(changes, "", Action.SAVE, before.save(), after.save());
    }

    private static void difference(List<String> changes, String slot, Action action, GameId before, GameId after) {
        if (before == after) return;
        changes.add(slot + label(action));
        changes.add(sourceLabel(before) + " -> " + sourceLabel(after));
    }

    private static String sourceLabel(GameId game) {
        return game == null ? UiMessages.text("settings.value.automatic") : MenuChrome.gameBadgeText(game.code());
    }

    private static String moveName(SpecialMove move) {
        return switch (move) {
            case ORIGINAL -> label(Action.DEFAULT);
            case INSTA_SHIELD -> label(Action.SHIELD);
            case HOMING_ATTACK -> UiMessages.text("launch.team.homing_attack");
            case DROP_DASH -> UiMessages.text("launch.team.drop_dash");
        };
    }

    private static String label(Action action) {
        return switch (action) {
            case CARDS -> UiMessages.text("launch.item.team");
            case CHARACTER -> UiMessages.text("launch.item.character");
            case SOURCE -> UiMessages.text("launch.item.borrow");
            case SPECIAL -> UiMessages.text("launch.team.special_move");
            case ADVANCED -> UiMessages.text("settings.category.advanced");
            case GAMEPLAY -> UiMessages.text("settings.category.gameplay");
            case SPRITES -> UiMessages.text("launch.team.sprites");
            case MOVES -> UiMessages.text("launch.team.moves");
            case SOUND -> UiMessages.text("settings.category.audio");
            case CHARGE -> UiMessages.text("launch.team.charge");
            case SHIELD -> UiMessages.text("launch.team.shield");
            case SPEED -> UiMessages.text("launch.team.speed");
            case STEERING -> UiMessages.text("launch.team.steering");
            case SAVE -> UiMessages.text("launch.team.save");
            case EARLIER -> UiMessages.text("settings.sidekicks.move_earlier");
            case LATER -> UiMessages.text("settings.sidekicks.move_later");
            case REMOVE -> UiMessages.text("settings.sidekicks.remove");
            case DEFAULT -> UiMessages.text("settings.screen.default");
            case DONE -> UiMessages.text("settings.sidekicks.done");
        };
    }

    void render(PixelFont font, int viewportWidth) {
        width = viewportWidth;
        keepVisible();
        font.beginMegaBatch();
        try {
            String title = label(switch (page) {
                case TEAM -> Action.CARDS;
                case ADVANCED -> Action.ADVANCED;
                case GAMEPLAY -> Action.GAMEPLAY;
            });
            String scope = page == Page.ADVANCED
                    ? (slot + 1) + "  " + MenuChrome.gameBadgeText(member().source().code())
                    : MenuChrome.gameBadgeText(plan.host().code());
            MenuChrome.page(font, width, MenuStyle.pageText(title, width - 48 - MenuChrome.compactWidth(scope), 1, ticks),
                    scope, null);
            var actions = actions();
            for (int i = 0; i < actions.size(); i++) {
                Action action = actions.get(i);
                Box bounds = box(actions, i);
                if (action == Action.CARDS) drawCards(font, bounds, i == cursor);
                else if (isChoice(action)) drawRow(font, action, bounds, i == cursor);
                else MenuChrome.button(font, bounds.x() + 2, bounds.y() + 2, bounds.width() - 4, bounds.height() - 4,
                        text(label(action), bounds.width() - 14, i == cursor), i == cursor, action == Action.DONE, ticks);
            }
            if (actions.contains(Action.SPECIAL)) drawMoveHint(font);
            drawFooter(font, actions.get(cursor));
        } finally {
            font.endMegaBatch();
        }
    }

    private void drawMoveHint(PixelFont font) {
        String hint = switch (member().specialMove()) {
            case ORIGINAL -> UiMessages.text("launch.team.default_hint");
            case INSTA_SHIELD -> UiMessages.text("launch.team.shield_hint");
            case HOMING_ATTACK -> UiMessages.text("launch.team.homing_hint");
            case DROP_DASH -> {
                // Heroes changes the leader, not the controller that leads the team.
                String key = lastInput == null ? "A"
                        : ButtonPrompts.label(lastInput, 0, ButtonPrompts.Button.A).orElse("A");
                yield UiMessages.text("launch.team.drop_dash_hint", Map.of("key", key));
            }
        };
        String line = MenuStyle.pageText(hint, span() - 8, MenuStyle.COMPACT, ticks);
        int y = 161 + (18 - MenuChrome.compactLineHeight()) / 2 + MenuChrome.compactMetrics().above();
        MenuChrome.compact(font, line, (width - MenuChrome.compactWidth(line)) / 2, y, MenuChrome.TEXT);
    }

    private void drawFooter(PixelFont font, Action action) {
        var hints = new ArrayList<MenuChrome.Hint>();
        if (!TouchMenuFooter.labelsOnly()) {
            if (isChoice(action) || action == Action.CARDS) {
                hints.add(MenuChrome.leftRight(lastInput, UiMessages.text("launch.ui.change_caps")));
            }
            if (!isChoice(action)) {
                String choose = action == Action.CARDS && addFocused ? UiMessages.text("settings.sidekicks.add")
                        : UiMessages.text("settings.screen.choose_caps");
                hints.add(MenuChrome.hint(MenuChrome.confirmKey(lastInput), choose));
            }
        }
        hints.add(MenuChrome.hint(MenuChrome.backKey(lastInput), page == Page.TEAM
                ? UiMessages.text("settings.screen.cancel_caps") : UiMessages.text("launch.ui.back_caps")));
        String status = !games.containsAll(plan.donors()) ? UiMessages.text("settings.value.unavailable")
                : plan.members().size() > 32 ? UiMessages.text("settings.sidekicks.performance_warning") : null;
        MenuChrome.footer(font, width, status, hints, MenuChrome.controller(lastInput), ticks);
    }

    private void drawCards(PixelFont font, Box bounds, boolean focused) {
        int y = bounds.y() + 2;
        int h = bounds.height() - 4;
        int w = cardWidth();
        int end = firstCard + visibleCards();
        boolean namesFit = MenuChrome.compactLineHeight() <= 11;
        for (int i = firstCard; i < end; i++) {
            int x = cardX(i);
            var item = plan.members().get(i);
            boolean active = i == slot && !addFocused;
            if (active && focused) MenuChrome.focus(font, x, y, w, h, ticks);
            else {
                MenuChrome.panel(font, x, y, w, h);
                if (active) MenuChrome.outline(font, x, y, w, h, MenuChrome.CYAN, 1f, 1);
            }
            MenuChrome.compact(font, Integer.toString(i + 1), x + 4, y + 3 + MenuChrome.compactMetrics().above(),
                    active ? MenuChrome.GOLD : MenuChrome.MUTED);
            if (item.customized()) MenuChrome.icon(font, MenuChrome.Icon.GEAR, x + w - 11, y + 4, MenuChrome.AMBER);
            portraits.draw(font, item.sprites(), item.character(), x + w / 2 - 16, y + (namesFit ? 6 : 12));
            if (namesFit) {
                String name = text(names.apply(item.character().persisted()), w - 5, active);
                MenuChrome.compact(font, name, x + (w - MenuChrome.compactWidth(name)) / 2,
                        y + 39 + MenuChrome.compactMetrics().above(), active ? MenuChrome.WHITE : MenuChrome.TEXT);
            }
            int badge = Math.max(28, MenuChrome.tagWidth(MenuChrome.gameBadgeText(item.source().code())));
            MenuChrome.gameBadge(font, x + (w - badge) / 2, y + h - 5 - MenuChrome.compactLineHeight(),
                    item.source().code(), badge);
        }
        MenuChrome.button(font, cardX(end), y, 28, h, "+", focused && addFocused, false, ticks);
        if (firstCard > 0) MenuChrome.triangle(font, cardX(firstCard) - 10, y + 30, 4, 'L', MenuChrome.CYAN, 1);
        if (end < plan.members().size()) MenuChrome.triangle(font, cardX(end) + 34, y + 30, 4, 'R', MenuChrome.CYAN, 1);
    }

    private String text(String text, int room, boolean focused) {
        return focused ? MenuStyle.marquee(text, room, MenuStyle.COMPACT, ticks / 8)
                : MenuStyle.pageText(text, room, MenuStyle.COMPACT, ticks);
    }

    private void drawRow(PixelFont font, Action action, Box bounds, boolean focused) {
        int x = bounds.x() + 2;
        int y = bounds.y() + 2;
        int w = bounds.width() - 4;
        int h = bounds.height() - 4;
        if (focused) MenuChrome.focus(font, x, y, w, h, ticks);
        else MenuChrome.panel(font, x, y, w, h);
        int baseline = y + (h - MenuChrome.compactLineHeight()) / 2 + MenuChrome.compactMetrics().above() + 1;
        GameId source = value(action);
        Boolean enabled = source == null ? null : enabled(action, source);
        boolean editable = switch (action) {
            case SPECIAL -> true;
            case CHARACTER -> canChange(characters(), member().character());
            default -> canChange(choices(action), source);
        };
        if (enabled != null) MenuChrome.toggle(font, x + w / 2 - 12, y + (h - 7) / 2, enabled, editable);
        String caption = text(label(action), w / 2 - (enabled == null ? 12 : 24), focused);
        MenuChrome.compact(font, caption, x + 7, baseline, focused ? MenuChrome.WHITE : MenuChrome.TEXT);
        String display = switch (action) {
            case SPECIAL -> moveName(member().specialMove());
            case CHARACTER -> names.apply(member().character().persisted());
            case SPEED -> plan.speedOverride() == null ? UiMessages.text("settings.value.automatic")
                    : LaunchConfigPanel.borrowLabel(source.code());
            default -> LaunchConfigPanel.borrowLabel(source.code());
        };
        String shown = text(display, w / 2 - 38, focused);
        boolean unavailable = action == Action.SPECIAL ? !specialMoves.contains(member().specialMove())
                : source != null && !games.contains(source);
        MenuChrome.compact(font, shown, x + (3 * w / 4) - MenuChrome.compactWidth(shown) / 2, baseline,
                unavailable ? MenuChrome.RED : !editable ? MenuChrome.DIM : focused ? MenuChrome.GOLD : MenuChrome.CYAN);
        if (editable) {
            float[] arrow = focused ? MenuChrome.GOLD : MenuChrome.CYAN;
            MenuChrome.triangle(font, x + w / 2 + 9, y + (h - 6) / 2, 3, 'L', arrow, 1f);
            MenuChrome.triangle(font, x + w - 12, y + (h - 6) / 2, 3, 'R', arrow, 1f);
        } else MenuChrome.icon(font, MenuChrome.Icon.LOCK, x + w - 13, y + (h - 7) / 2, MenuChrome.MUTED);
    }

    private static <T> boolean canChange(List<T> choices, T current) {
        return !choices.isEmpty() && (choices.size() > 1 || !choices.contains(current));
    }

    private Boolean enabled(Action action, GameId game) {
        return switch (action) {
            case STEERING -> portraits.preview(game).rules().playerMovement().air().rollJumpKeepsAirControl();
            case SAVE -> game == GameId.S3K;
            case SHIELD -> portraits.preview(game).rules().playerCapability().instaShieldEnabled();
            case CHARGE -> {
                var abilities = portraits.preview(game).rules().playerCapability();
                yield abilities.spindashEnabled() || abilities.timedChargeMoves();
            }
            default -> null;
        };
    }
}
