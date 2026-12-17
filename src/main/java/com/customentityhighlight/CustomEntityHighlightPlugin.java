package com.customentityhighlight;

import com.google.common.base.Strings;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Provides;
import java.awt.event.KeyEvent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.regex.MatchResult;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.ItemComposition;
import net.runelite.api.KeyCode;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.DecorativeObjectDespawned;
import net.runelite.api.events.DecorativeObjectSpawned;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GroundObjectDespawned;
import net.runelite.api.events.GroundObjectSpawned;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.NpcChanged;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.PostMenuSort;
import net.runelite.api.events.WallObjectDespawned;
import net.runelite.api.events.WallObjectSpawned;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.Keybind;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemEquipmentStats;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStats;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;

@Slf4j
@PluginDescriptor(
	name = "Custom Entity Highlight",
	description = "Highlights NPCs, objects and items by right-click menu option or name",
	tags = {"highlight", "menu", "option", "name", "npc", "object", "item", "inventory", "bank"}
)
public class CustomEntityHighlightPlugin extends Plugin
{
	// Menu entries for an NPC's or object's own options, which left-click swaps can move
	private static final Set<MenuAction> NPC_OPTIONS = EnumSet.of(MenuAction.NPC_FIRST_OPTION,
		MenuAction.NPC_SECOND_OPTION, MenuAction.NPC_THIRD_OPTION, MenuAction.NPC_FOURTH_OPTION,
		MenuAction.NPC_FIFTH_OPTION);
	private static final Set<MenuAction> OBJECT_OPTIONS = EnumSet.of(MenuAction.GAME_OBJECT_FIRST_OPTION,
		MenuAction.GAME_OBJECT_SECOND_OPTION, MenuAction.GAME_OBJECT_THIRD_OPTION,
		MenuAction.GAME_OBJECT_FOURTH_OPTION, MenuAction.GAME_OBJECT_FIFTH_OPTION);

	private static final String MENU_OPTION = "Custom Entity Highlight";
	private static final String ADD_OPTION = "Add to";
	private static final String REMOVE_OPTION = "Remove from";
	private static final String EXAMINE = "Examine";
	// Unnamed definitions are named "null" in the cache
	private static final String NULL_NAME = "null";

	private static final Type GROUP_LIST_TYPE = new TypeToken<List<HighlightGroup>>()
	{
	}.getType();

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ConfigManager configManager;

	@Inject
	private Gson gson;

	@Inject
	private CustomEntityHighlightOverlay overlay;

	@Inject
	private CustomEntityHighlightItemOverlay itemOverlay;

	@Inject
	private ItemManager itemManager;

	@Inject
	private CustomEntityHighlightConfig config;

	@Inject
	private KeyManager keyManager;

	private CustomEntityHighlightPanel panel;
	private NavigationButton navigationButton;

	/**
	 * Turns groups on and off with their toggle keybinds. Goes through the panel, which holds the copies of the
	 * groups that are saved. Key events arrive on the Swing thread, like the panel's edits.
	 */
	private final KeyListener toggleKeyListener = new KeyListener()
	{
		// The keybind being held, so key repeat doesn't toggle again until it's released
		private Keybind held;
		// Whether to swallow the typed character of a held non-modifier key, so it isn't typed into chat
		private boolean consumingTyped;

		@Override
		public void keyTyped(KeyEvent e)
		{
			if (consumingTyped)
			{
				e.consume();
			}
		}

		@Override
		public void keyPressed(KeyEvent e)
		{
			Keybind keybind = panel != null ? panel.findToggleKeybind(e) : null;
			if (keybind == null)
			{
				return;
			}

			if (!keybind.equals(held))
			{
				held = keybind;
				panel.toggleGroups(keybind);
			}
			// Modifiers are left for the game, e.g. Shift for other plugins' shift-click options
			if (Keybind.getModifierForKeyCode(e.getKeyCode()) == null)
			{
				consumingTyped = true;
				e.consume();
			}
		}

		@Override
		public void keyReleased(KeyEvent e)
		{
			if (held != null && held.matches(e))
			{
				held = null;
				consumingTyped = false;
			}
		}

		@Override
		public void focusLost()
		{
			held = null;
			consumingTyped = false;
		}
	};

	/**
	 * The groups being drawn. Only touched on the client thread; the panel edits its own copies.
	 */
	@Getter(AccessLevel.PACKAGE)
	private List<HighlightGroup> groups = Collections.emptyList();

	// Parsed entries of each group, by group index
	private List<GroupMatcher> matchers = Collections.emptyList();

	/**
	 * NPCs that have, or can transform into something that has, an option matching any group.
	 */
	@Getter(AccessLevel.PACKAGE)
	private final Set<NPC> npcs = new HashSet<>();

	/**
	 * Objects that have, or can transform into something that has, an option matching any group.
	 */
	@Getter(AccessLevel.PACKAGE)
	private final Set<TileObject> objects = new HashSet<>();

	// Definition id -> indexes of the groups whose entries match one of that definition's options
	private final Map<Integer, BitSet> npcMatches = new HashMap<>();
	private final Map<Integer, BitSet> objectMatches = new HashMap<>();
	// Item id, as shown in an inventory or bank -> indexes of the groups whose entries match the item
	private final Map<Integer, BitSet> itemMatches = new HashMap<>();
	// Definition id -> indexes of the groups that match it as another player's pet, which can't be interacted with
	private final Map<Integer, BitSet> otherFollowerMatches = new HashMap<>();

	// Group index and definition id -> that group's match on the option or name, for Match and Custom labels
	private final Map<Long, MatchResult> npcMatchResults = new HashMap<>();
	private final Map<Long, MatchResult> objectMatchResults = new HashMap<>();

	// How many entities or items each group highlights, by group index, as counted by the overlays while they draw:
	// in the frame being drawn, and in the last whole frame. Switched-off groups count what they would highlight.
	private int[] frameCounts = new int[0];
	private int[] lastFrameCounts = new int[0];
	// The counts last sent to the panel
	private int[] shownCounts = new int[0];

	@Provides
	CustomEntityHighlightConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(CustomEntityHighlightConfig.class);
	}

	@Override
	protected void startUp()
	{
		panel = injector.getInstance(CustomEntityHighlightPanel.class);
		navigationButton = NavigationButton.builder()
			.tooltip("Custom Entity Highlight")
			.icon(ImageUtil.loadImageResource(getClass(), "panel_icon.png"))
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navigationButton);

		overlayManager.add(overlay);
		overlayManager.add(itemOverlay);
		keyManager.registerKeyListener(toggleKeyListener);
		clientThread.invoke(this::loadGroups);
	}

	@Override
	protected void shutDown()
	{
		keyManager.unregisterKeyListener(toggleKeyListener);
		overlayManager.remove(overlay);
		overlayManager.remove(itemOverlay);
		itemOverlay.clearCache();
		clientToolbar.removeNavigation(navigationButton);
		navigationButton = null;
		panel = null;

		clientThread.invoke(() ->
		{
			npcs.clear();
			objects.clear();
			npcMatches.clear();
			objectMatches.clear();
			itemMatches.clear();
			otherFollowerMatches.clear();
			npcMatchResults.clear();
			objectMatchResults.clear();
			groups = Collections.emptyList();
			matchers = Collections.emptyList();
		});
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (CustomEntityHighlightConfig.GROUP.equals(event.getGroup())
			&& CustomEntityHighlightConfig.GROUPS_KEY.equals(event.getKey()))
		{
			clientThread.invoke(this::loadGroups);
		}
	}

	@Subscribe
	public void onProfileChanged(ProfileChanged event)
	{
		clientThread.invoke(this::loadGroups);
		SwingUtilities.invokeLater(() ->
		{
			if (panel != null)
			{
				panel.rebuild();
			}
		});
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case LOADING:
				// Objects are respawned after the scene loads
				objects.clear();
				break;
			case LOGIN_SCREEN:
			case HOPPING:
				objects.clear();
				npcs.clear();
				// Nothing is drawn until the next login, and the counts are only sent on game ticks
				showCounts(new int[0]);
				break;
		}
	}

	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		// Start counting a new frame, reusing the older array
		int[] finished = frameCounts;
		frameCounts = lastFrameCounts.length == groups.size() ? lastFrameCounts : new int[groups.size()];
		Arrays.fill(frameCounts, 0);
		lastFrameCounts = finished;
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		showCounts(lastFrameCounts);
	}

	/**
	 * Counts one entity or item that the group at this index highlights in the frame being drawn.
	 */
	void countHighlighted(int groupIndex)
	{
		// Groups added since the frame started aren't counted until the next one
		if (groupIndex < frameCounts.length)
		{
			frameCounts[groupIndex]++;
		}
	}

	/**
	 * Sends the panel the highlight counts, if they changed.
	 */
	private void showCounts(int[] counts)
	{
		if (Arrays.equals(counts, shownCounts))
		{
			return;
		}

		int[] shown = counts.clone();
		shownCounts = shown;
		SwingUtilities.invokeLater(() ->
		{
			if (panel != null)
			{
				panel.setHighlightCounts(shown);
			}
		});
	}

	/**
	 * Moves the option chosen by a left-click swapping group to the top of the menu, for the entity the
	 * left-click option belongs to.
	 */
	@Subscribe
	public void onPostMenuSort(PostMenuSort event)
	{
		if (client.isMenuOpen() || matchers.isEmpty())
		{
			return;
		}

		Menu menu = client.getMenu();
		MenuEntry[] entries = menu.getMenuEntries();
		if (entries.length < 2)
		{
			return;
		}

		MenuEntry top = entries[entries.length - 1];
		boolean isNpc = NPC_OPTIONS.contains(top.getType());
		if (!isNpc && !OBJECT_OPTIONS.contains(top.getType()))
		{
			return;
		}

		BitSet matches;
		if (isNpc)
		{
			NPCComposition comp = top.getNpc() != null ? top.getNpc().getTransformedComposition() : null;
			matches = comp != null ? getMatchingGroups(top.getNpc(), comp) : null;
		}
		else
		{
			ObjectComposition comp = getCurrentComposition(top.getIdentifier());
			matches = comp != null ? getMatchingGroups(comp) : null;
		}
		if (matches == null)
		{
			return;
		}

		// The same entity's options, top first; others are left null so they can't be chosen.
		// Deprioritized options, such as Attack under the game's attack option setting, are never promoted.
		String[] options = new String[entries.length];
		for (int i = 0; i < entries.length; i++)
		{
			MenuEntry entry = entries[entries.length - 1 - i];
			if (!entry.isDeprioritized() && isSameEntity(entry, top, isNpc))
			{
				options[i] = entry.getOption();
			}
		}

		for (int g = matches.nextSetBit(0); g >= 0; g = matches.nextSetBit(g + 1))
		{
			HighlightGroup group = groups.get(g);
			if (!group.isEnabled() || !group.isSwapLeftClick()
				|| !(isNpc ? group.isHighlightNpcs() : group.isHighlightObjects()))
			{
				continue;
			}

			int option = matchers.get(g).firstMatchingOption(options);
			if (option >= 0)
			{
				if (option > 0)
				{
					int index = entries.length - 1 - option;
					MenuEntry chosen = entries[index];
					System.arraycopy(entries, index + 1, entries, index, entries.length - 1 - index);
					entries[entries.length - 1] = chosen;
					menu.setMenuEntries(entries);
				}
				return;
			}
		}
	}

	/**
	 * On shift-right-click, adds an entry beside each NPC's, object's and item's Examine with a submenu of the
	 * highlights of that kind allowed by the Context Menu Whitelist, which adds its name to the chosen highlight's
	 * Names, or removes it if it's listed.
	 */
	@Subscribe
	public void onMenuOpened(MenuOpened event)
	{
		if (!client.isKeyPressed(KeyCode.KC_SHIFT) || groups.isEmpty())
		{
			return;
		}

		ContextMenuWhitelist whitelist = new ContextMenuWhitelist(config.contextMenuWhitelist());

		// From the top down, so the entries added below an entry don't move the ones still to come
		MenuEntry[] entries = event.getMenuEntries();
		for (int i = entries.length - 1; i >= 0; i--)
		{
			MenuEntry entry = entries[i];
			String name = examinedName(entry);
			if (name == null)
			{
				continue;
			}

			HighlightType type = isItemEntry(entry) ? HighlightType.ITEM : HighlightType.OBJECT;
			// Names match in any case, so they're added in lowercase
			addHighlightMenu(i, entry.getTarget(), GroupMatcher.literalEntry(name.toLowerCase(Locale.ROOT)), type,
				whitelist);
		}
	}

	private void addHighlightMenu(int index, String target, String nameEntry, HighlightType type,
		ContextMenuWhitelist whitelist)
	{
		Menu submenu = null;
		for (int g = 0; g < groups.size(); g++)
		{
			HighlightGroup group = groups.get(g);
			if (group.getTypeOrDefault() != type || !whitelist.allows(group))
			{
				continue;
			}

			if (submenu == null)
			{
				submenu = client.getMenu().createMenuEntry(index)
					.setOption(MENU_OPTION)
					.setTarget(target)
					.setType(MenuAction.RUNELITE)
					.createSubMenu();
			}

			int groupIndex = g;
			boolean listed = GroupMatcher.hasEntry(group.getEntityNames(), nameEntry);
			// Each added below the last, so the submenu lists the highlights in the panel's order
			submenu.createMenuEntry(0)
				.setOption(listed ? REMOVE_OPTION : ADD_OPTION)
				.setTarget(ColorUtil.wrapWithColorTag(Text.escapeJagex(group.getName()), group.getHighlightColorValue()))
				.setType(MenuAction.RUNELITE)
				.onClick(e -> SwingUtilities.invokeLater(() ->
				{
					if (panel != null)
					{
						panel.setNameListed(groupIndex, type, nameEntry, !listed);
					}
				}));
		}
	}

	/**
	 * Returns the name, without tags, of the NPC, object or item an Examine entry is for, or null if the entry isn't
	 * one or the thing has no name.
	 */
	private String examinedName(MenuEntry entry)
	{
		String name;
		switch (entry.getType())
		{
			case EXAMINE_NPC:
			{
				NPC npc = entry.getNpc();
				NPCComposition comp = npc != null ? npc.getTransformedComposition() : null;
				name = comp != null ? comp.getName() : null;
				break;
			}
			case EXAMINE_OBJECT:
			{
				ObjectComposition comp = getCurrentComposition(entry.getIdentifier());
				name = comp != null ? comp.getName() : null;
				break;
			}
			case EXAMINE_ITEM_GROUND:
				name = itemName(entry.getIdentifier());
				break;
			default:
				name = isItemEntry(entry) ? itemName(entry.getItemId()) : null;
				break;
		}

		if (name == null)
		{
			return null;
		}
		name = Text.removeTags(name).trim();
		return name.isEmpty() || NULL_NAME.equals(name) ? null : name;
	}

	/**
	 * Whether the entry is a ground item's Examine, or the Examine of an item in an interface such as the inventory
	 * or bank.
	 */
	private static boolean isItemEntry(MenuEntry entry)
	{
		return entry.getType() == MenuAction.EXAMINE_ITEM_GROUND
			|| (entry.getWidget() != null && entry.getItemId() >= 0 && EXAMINE.equals(Text.removeTags(entry.getOption())));
	}

	/**
	 * Returns the name of the item, or of the item a noted item or bank placeholder stands for.
	 */
	private String itemName(int itemId)
	{
		ItemComposition comp = client.getItemDefinition(itemManager.canonicalize(itemId));
		return comp != null ? comp.getName() : null;
	}

	private static boolean isSameEntity(MenuEntry entry, MenuEntry top, boolean isNpc)
	{
		if (isNpc)
		{
			return NPC_OPTIONS.contains(entry.getType()) && entry.getNpc() == top.getNpc();
		}

		return OBJECT_OPTIONS.contains(entry.getType())
			&& entry.getIdentifier() == top.getIdentifier()
			&& entry.getParam0() == top.getParam0()
			&& entry.getParam1() == top.getParam1()
			&& entry.getWorldViewId() == top.getWorldViewId();
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned event)
	{
		addNpc(event.getNpc());
	}

	@Subscribe
	public void onNpcChanged(NpcChanged event)
	{
		NPC npc = event.getNpc();
		npcs.remove(npc);
		addNpc(npc);
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		npcs.remove(event.getNpc());
	}

	@Subscribe
	public void onGameObjectSpawned(GameObjectSpawned event)
	{
		addObject(event.getGameObject());
	}

	@Subscribe
	public void onGameObjectDespawned(GameObjectDespawned event)
	{
		objects.remove(event.getGameObject());
	}

	@Subscribe
	public void onWallObjectSpawned(WallObjectSpawned event)
	{
		addObject(event.getWallObject());
	}

	@Subscribe
	public void onWallObjectDespawned(WallObjectDespawned event)
	{
		objects.remove(event.getWallObject());
	}

	@Subscribe
	public void onDecorativeObjectSpawned(DecorativeObjectSpawned event)
	{
		addObject(event.getDecorativeObject());
	}

	@Subscribe
	public void onDecorativeObjectDespawned(DecorativeObjectDespawned event)
	{
		objects.remove(event.getDecorativeObject());
	}

	@Subscribe
	public void onGroundObjectSpawned(GroundObjectSpawned event)
	{
		addObject(event.getGroundObject());
	}

	@Subscribe
	public void onGroundObjectDespawned(GroundObjectDespawned event)
	{
		objects.remove(event.getGroundObject());
	}

	/**
	 * Reads the saved groups. Returns new objects on every call, so callers can edit them freely.
	 */
	List<HighlightGroup> readSavedGroups()
	{
		String json = config.groups();
		if (Strings.isNullOrEmpty(json))
		{
			return new ArrayList<>();
		}

		try
		{
			List<HighlightGroup> saved = gson.fromJson(json, GROUP_LIST_TYPE);
			if (saved != null)
			{
				saved.removeIf(group -> group == null);
				return saved;
			}
		}
		catch (JsonParseException e)
		{
			log.warn("Unable to parse saved highlights", e);
		}
		return new ArrayList<>();
	}

	void saveGroups(List<HighlightGroup> groups)
	{
		configManager.setConfiguration(CustomEntityHighlightConfig.GROUP, CustomEntityHighlightConfig.GROUPS_KEY,
			gson.toJson(groups, GROUP_LIST_TYPE));
	}

	/**
	 * Returns the indexes of the groups that match the NPC in its current form, or null if none do.
	 */
	BitSet getMatchingGroups(NPC npc, NPCComposition current)
	{
		// Other players' pets only offer Examine, whatever their definition lists
		boolean otherFollower = current.isFollower() && npc != client.getFollower();
		return nullIfEmpty(otherFollower ? otherFollowerMatches(current.getId()) : npcMatches(current.getId()));
	}

	/**
	 * Returns the indexes of the groups that match the object's current form, or null if none do.
	 */
	BitSet getMatchingGroups(ObjectComposition current)
	{
		return nullIfEmpty(objectMatches(current.getId()));
	}

	/**
	 * Returns the indexes of the groups that match an item in an inventory or bank, or null if none do.
	 * Noted items and bank placeholders match as the item they stand for.
	 */
	BitSet getItemMatchingGroups(int itemId)
	{
		if (matchers.isEmpty())
		{
			return null;
		}

		return nullIfEmpty(itemMatches.computeIfAbsent(itemId, id ->
		{
			ItemComposition comp = client.getItemDefinition(itemManager.canonicalize(id));
			if (comp == null)
			{
				return new BitSet();
			}

			// Only item groups match items. Every item can be used, so items count as interactable whatever
			// options they list.
			BitSet matches = new BitSet();
			for (int i = 0; i < matchers.size(); i++)
			{
				GroupMatcher matcher = matchers.get(i);
				if (matcher.isItemHighlight() && matcher.matches(comp.getName(), comp.getInventoryActions()))
				{
					matches.set(i);
				}
			}
			return matches;
		}));
	}

	/**
	 * Whether an item passes an item group's additional filters. Checked as the item is drawn rather than cached,
	 * since Grand Exchange prices load after startup and change over time; each check is only a lookup.
	 * Noted items and bank placeholders are priced and slotted as the item they stand for.
	 */
	boolean passesItemFilters(HighlightGroup group, int itemId, int quantity)
	{
		if (group.isQuantityFilter() && !group.getQuantityComparisonOrDefault().test(quantity, group.getQuantityValue()))
		{
			return false;
		}
		if (!group.isPriceFilter() && !group.isSlotFilter())
		{
			return true;
		}

		int id = itemManager.canonicalize(itemId);
		if (group.isPriceFilter()
			&& !group.getPriceComparisonOrDefault().test(itemPrice(id, group.getPriceSourceOrDefault()), group.getPriceValue()))
		{
			return false;
		}
		if (group.isSlotFilter())
		{
			ItemStats stats = itemManager.getItemStats(id);
			ItemEquipmentStats equipment = stats != null && stats.isEquipable() ? stats.getEquipment() : null;
			return equipment != null && group.getItemSlotOrDefault().accepts(equipment.getSlot());
		}
		return true;
	}

	private long itemPrice(int id, PriceSource source)
	{
		switch (source)
		{
			case HA:
				return haPrice(id);
			case HIGHEST:
				return Math.max(itemManager.getItemPrice(id), haPrice(id));
			case GE:
			default:
				return itemManager.getItemPrice(id);
		}
	}

	private int haPrice(int id)
	{
		ItemComposition comp = client.getItemDefinition(id);
		return comp != null ? comp.getHaPrice() : 0;
	}

	/**
	 * Returns the group's match on the option or name, as the game writes it, of the NPC's current form, or null if it doesn't match.
	 */
	MatchResult getMatch(int group, NPCComposition current)
	{
		return npcMatchResults.computeIfAbsent(matchKey(group, current.getId()),
			k -> matchers.get(group).match(current.getName(), current.getActions()));
	}

	/**
	 * Returns the group's match on the option or name, as the game writes it, of the object's current form, or null if it doesn't match.
	 */
	MatchResult getMatch(int group, ObjectComposition current)
	{
		return objectMatchResults.computeIfAbsent(matchKey(group, current.getId()),
			k -> matchers.get(group).match(current.getName(), current.getActions()));
	}

	private static long matchKey(int group, int id)
	{
		return ((long) group << 32) | (id & 0xFFFFFFFFL);
	}

	private static BitSet nullIfEmpty(BitSet matches)
	{
		return matches.isEmpty() ? null : matches;
	}

	/**
	 * Returns the object's current form, following any varbit-driven transformation.
	 */
	ObjectComposition getCurrentComposition(TileObject object)
	{
		return getCurrentComposition(object.getId());
	}

	private ObjectComposition getCurrentComposition(int id)
	{
		ObjectComposition comp = client.getObjectDefinition(id);
		if (comp != null && comp.getImpostorIds() != null)
		{
			comp = comp.getImpostor();
		}
		return comp;
	}

	private void loadGroups()
	{
		List<HighlightGroup> loaded = readSavedGroups();
		List<GroupMatcher> loadedMatchers = new ArrayList<>(loaded.size());
		for (HighlightGroup group : loaded)
		{
			loadedMatchers.add(GroupMatcher.of(group));
		}

		groups = loaded;

		// Appearance changes don't affect which entities match, so only rescan when the entries change
		if (!loadedMatchers.equals(matchers))
		{
			matchers = loadedMatchers;
			npcMatches.clear();
			objectMatches.clear();
			itemMatches.clear();
			otherFollowerMatches.clear();
			npcMatchResults.clear();
			objectMatchResults.clear();
			npcs.clear();
			objects.clear();

			if (client.getGameState() == GameState.LOGGED_IN)
			{
				rescan(client.getTopLevelWorldView());
			}
		}
	}

	private void rescan(WorldView worldView)
	{
		for (NPC npc : worldView.npcs())
		{
			addNpc(npc);
		}

		Scene scene = worldView.getScene();
		for (Tile[][] plane : scene.getTiles())
		{
			for (Tile[] row : plane)
			{
				for (Tile tile : row)
				{
					if (tile == null)
					{
						continue;
					}

					GameObject[] gameObjects = tile.getGameObjects();
					if (gameObjects != null)
					{
						for (GameObject gameObject : gameObjects)
						{
							// Players and NPCs also occupy game object slots
							if (gameObject != null && !(gameObject.getRenderable() instanceof Actor))
							{
								addObject(gameObject);
							}
						}
					}

					addObject(tile.getWallObject());
					addObject(tile.getDecorativeObject());
					addObject(tile.getGroundObject());
				}
			}
		}

		for (WorldView subWorldView : worldView.worldViews())
		{
			rescan(subWorldView);
		}
	}

	private void addNpc(NPC npc)
	{
		if (matchers.isEmpty() || npc == null)
		{
			return;
		}

		NPCComposition comp = npc.getComposition();
		if (comp == null)
		{
			return;
		}

		if (!npcMatches(comp.getId()).isEmpty() || anyIdMatches(comp.getConfigs(), this::npcMatches))
		{
			npcs.add(npc);
		}
	}

	private void addObject(TileObject object)
	{
		if (matchers.isEmpty() || object == null)
		{
			return;
		}

		ObjectComposition comp = client.getObjectDefinition(object.getId());
		if (comp == null)
		{
			return;
		}

		if (!objectMatches(comp.getId()).isEmpty() || anyIdMatches(comp.getImpostorIds(), this::objectMatches))
		{
			objects.add(object);
		}
	}

	private BitSet npcMatches(int id)
	{
		return npcMatches.computeIfAbsent(id, i ->
		{
			NPCComposition comp = client.getNpcDefinition(i);
			return comp != null ? matchingGroups(comp.getName(), comp.getActions(), comp.isInteractible()) : new BitSet();
		});
	}

	private BitSet otherFollowerMatches(int id)
	{
		return otherFollowerMatches.computeIfAbsent(id, i ->
		{
			NPCComposition comp = client.getNpcDefinition(i);
			return comp != null ? matchingGroups(comp.getName(), comp.getActions(), false) : new BitSet();
		});
	}

	private BitSet objectMatches(int id)
	{
		return objectMatches.computeIfAbsent(id, i ->
		{
			ObjectComposition comp = client.getObjectDefinition(i);
			// Objects have no clickable flag; whether they have options decides it
			return comp != null ? matchingGroups(comp.getName(), comp.getActions(), true) : new BitSet();
		});
	}

	private static boolean anyIdMatches(int[] ids, IntFunction<BitSet> matches)
	{
		if (ids == null)
		{
			return false;
		}

		for (int id : ids)
		{
			if (id != -1 && !matches.apply(id).isEmpty())
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Returns the indexes of the object groups that match an NPC or object definition.
	 */
	private BitSet matchingGroups(String name, String[] actions, boolean clickable)
	{
		BitSet matches = new BitSet();
		for (int i = 0; i < matchers.size(); i++)
		{
			GroupMatcher matcher = matchers.get(i);
			if (!matcher.isItemHighlight() && matcher.matches(name, actions, clickable))
			{
				matches.set(i);
			}
		}
		return matches;
	}
}
