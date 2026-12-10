package com.customentityhighlight;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.awt.Color;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.lang.reflect.Type;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import net.runelite.client.config.Keybind;
import org.junit.Test;

public class HighlightGroupTest
{
	private static final Type GROUP_LIST_TYPE = new TypeToken<List<HighlightGroup>>()
	{
	}.getType();

	private final Gson gson = new Gson();

	@Test
	public void roundTripsThroughJson()
	{
		HighlightGroup group = new HighlightGroup();
		group.setName("Thieving");
		group.setSwapLeftClick(true);
		group.setInteractableOnly(true);
		group.setAdvancedExpanded(true);
		group.setMenuOptions("pick*, steal-from");
		group.setStyle(HighlightStyle.CLICKBOX);
		group.setHighlightColor(new Color(255, 128, 0, 200).getRGB());
		group.setShowNames(true);
		group.setLabelSource(LabelSource.MATCH);
		group.setCustomLabel("Pickpocket");
		group.setUseLabelColor(true);
		group.setLabelColor(Color.YELLOW.getRGB());
		group.setToggleKeybind(new Keybind(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK));

		List<HighlightGroup> loaded = gson.fromJson(gson.toJson(Collections.singletonList(group), GROUP_LIST_TYPE), GROUP_LIST_TYPE);

		assertEquals(Collections.singletonList(group), loaded);
		assertEquals(new Color(255, 128, 0, 200), loaded.get(0).getHighlightColorValue());
		assertEquals(Color.YELLOW, loaded.get(0).getLabelColorValue());
		assertEquals(new Keybind(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK), loaded.get(0).getToggleKeybind());
	}

	@Test
	public void roundTripsThroughExportString()
	{
		HighlightGroup group = new HighlightGroup();
		group.setName("Banks");
		group.setMenuOptions("bank\ncollect");
		group.setEntityNames("/bank(er)?/");
		group.setStyle(HighlightStyle.TILE);

		String exported = group.toExportString(gson);
		// Line breaks added by chat apps or editors are ignored
		String wrapped = exported.substring(0, 10) + "\r\n " + exported.substring(10) + "\n";

		assertEquals(group, HighlightGroup.fromExportString(gson, exported));
		assertEquals(group, HighlightGroup.fromExportString(gson, wrapped));
	}

	@Test
	public void exportStringLeavesOutPanelStateAndKeybind()
	{
		HighlightGroup group = new HighlightGroup();
		group.setEnabled(false);
		group.setAdvancedExpanded(true);
		group.setToggleKeybind(new Keybind(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK));

		String json = new String(Base64.getDecoder().decode(group.toExportString(gson)), StandardCharsets.UTF_8);
		assertFalse(json.contains("\"enabled\""));
		assertFalse(json.contains("\"advancedExpanded\""));
		assertFalse(json.contains("\"toggleKeyCode\""));
		assertFalse(json.contains("\"toggleModifiers\""));

		HighlightGroup imported = HighlightGroup.fromExportString(gson, group.toExportString(gson));
		assertTrue(imported.isEnabled());
		assertFalse(imported.isAdvancedExpanded());
		assertEquals(Keybind.NOT_SET, imported.getToggleKeybind());
	}

	@Test
	public void importResetsPanelStateFromOlderExportStrings()
	{
		HighlightGroup imported = HighlightGroup.fromExportString(gson,
			base64("{\"name\":\"Old\",\"enabled\":false,\"collapsed\":true,\"advancedExpanded\":true}"));

		assertEquals("Old", imported.getName());
		assertTrue(imported.isEnabled());
		assertFalse(imported.isAdvancedExpanded());
	}

	@Test
	public void rejectsInvalidExportStrings()
	{
		assertNull(HighlightGroup.fromExportString(gson, null));
		assertNull(HighlightGroup.fromExportString(gson, ""));
		assertNull(HighlightGroup.fromExportString(gson, "not base64!"));
		assertNull(HighlightGroup.fromExportString(gson, base64("[1, 2]")));
		assertNull(HighlightGroup.fromExportString(gson, base64("hello")));
		assertNull(HighlightGroup.fromExportString(gson, base64("{\"name\": ")));
	}

	private static String base64(String text)
	{
		return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
	}

	@Test
	public void missingFieldsUseDefaults()
	{
		List<HighlightGroup> loaded = gson.fromJson("[{\"name\":\"Old\",\"menuOptions\":\"bank\"}]", GROUP_LIST_TYPE);
		HighlightGroup group = loaded.get(0);

		assertTrue(group.isEnabled());
		// Groups saved before item highlights existed are object highlights
		assertEquals(HighlightType.OBJECT, group.getTypeOrDefault());
		assertFalse(group.isItemHighlight());
		assertFalse(group.isSwapLeftClick());
		assertFalse(group.isInteractableOnly());
		assertFalse(group.isAdvancedExpanded());
		assertTrue(group.isHighlightNpcs());
		assertEquals(HighlightStyle.OUTLINE, group.getStyleOrDefault());
		assertEquals(2, group.getBorderWidth());
		assertEquals(LabelSource.NAME, group.getLabelSourceOrDefault());
		assertEquals(LabelPosition.ABOVE, group.getLabelPositionOrDefault());
		assertEquals(Keybind.NOT_SET, group.getToggleKeybind());
	}

	@Test
	public void unknownLabelPositionFallsBackToAbove()
	{
		List<HighlightGroup> loaded = gson.fromJson("[{\"labelPosition\":\"NOT_A_POSITION\"}]", GROUP_LIST_TYPE);

		assertEquals(LabelPosition.ABOVE, loaded.get(0).getLabelPositionOrDefault());
	}

	@Test
	public void unknownStyleFallsBackToOutline()
	{
		List<HighlightGroup> loaded = gson.fromJson("[{\"style\":\"NOT_A_STYLE\"}]", GROUP_LIST_TYPE);

		assertEquals(HighlightStyle.OUTLINE, loaded.get(0).getStyleOrDefault());
	}

	@Test
	public void itemGroupsRoundTripThroughExportString()
	{
		HighlightGroup group = HighlightGroup.newItemGroup();
		group.setEntityNames("shark");
		group.setHighlightBank(false);
		group.setItemStyles(new ArrayList<>(Arrays.asList(ItemHighlightStyle.SQUARE_OUTLINE, ItemHighlightStyle.ITEM_FILL)));

		HighlightGroup imported = HighlightGroup.fromExportString(gson, group.toExportString(gson));

		assertEquals(group, imported);
		assertTrue(imported.isItemHighlight());
		assertTrue(imported.hasItemStyle(ItemHighlightStyle.SQUARE_OUTLINE));
		assertFalse(imported.hasItemStyle(ItemHighlightStyle.ITEM_OUTLINE));
		assertTrue(imported.hasItemStyle(ItemHighlightStyle.ITEM_FILL));
	}

	@Test
	public void newItemGroupsUseItemDefaults()
	{
		HighlightGroup group = HighlightGroup.newItemGroup();

		assertTrue(group.isItemHighlight());
		assertTrue(group.isHighlightInventory());
		assertTrue(group.isHighlightBank());
		assertEquals(Collections.singletonList(ItemHighlightStyle.ITEM_OUTLINE), group.getItemStyles());
	}

	@Test
	public void unknownItemStylesAreIgnored()
	{
		List<HighlightGroup> loaded = gson.fromJson("[{\"type\":\"ITEM\",\"itemStyles\":[\"NOT_A_STYLE\",\"ITEM_FILL\"]}]",
			GROUP_LIST_TYPE);
		HighlightGroup group = loaded.get(0);

		assertTrue(group.hasItemStyle(ItemHighlightStyle.ITEM_FILL));
		assertFalse(group.hasItemStyle(ItemHighlightStyle.ITEM_OUTLINE));
	}

	@Test
	public void additionalFiltersAreOffInGroupsSavedBeforeThem()
	{
		List<HighlightGroup> loaded = gson.fromJson("[{\"type\":\"ITEM\"}]", GROUP_LIST_TYPE);
		HighlightGroup group = loaded.get(0);

		assertFalse(group.isPriceFilter());
		assertFalse(group.isSlotFilter());
		assertFalse(group.isQuantityFilter());
		assertEquals(PriceSource.GE, group.getPriceSourceOrDefault());
		assertEquals(Comparison.GREATER_OR_EQUAL, group.getPriceComparisonOrDefault());
		assertEquals(ItemSlot.ANY, group.getItemSlotOrDefault());
		assertEquals(Comparison.LESS, group.getQuantityComparisonOrDefault());
	}

	@Test
	public void unknownFilterValuesFallBackToDefaults()
	{
		List<HighlightGroup> loaded = gson.fromJson("[{\"type\":\"ITEM\",\"priceSource\":\"WIKI\","
			+ "\"priceComparison\":\"NOT_EQUAL\",\"itemSlot\":\"POCKET\",\"quantityComparison\":\"NOT_EQUAL\"}]",
			GROUP_LIST_TYPE);
		HighlightGroup group = loaded.get(0);

		assertEquals(PriceSource.GE, group.getPriceSourceOrDefault());
		assertEquals(Comparison.GREATER_OR_EQUAL, group.getPriceComparisonOrDefault());
		assertEquals(ItemSlot.ANY, group.getItemSlotOrDefault());
		assertEquals(Comparison.LESS, group.getQuantityComparisonOrDefault());
	}

	@Test
	public void additionalFiltersRoundTripThroughExportString()
	{
		HighlightGroup group = HighlightGroup.newItemGroup();
		group.setPriceFilter(true);
		group.setPriceSource(PriceSource.HIGHEST);
		group.setPriceComparison(Comparison.LESS_OR_EQUAL);
		group.setPriceValue(250);
		group.setSlotFilter(true);
		group.setItemSlot(ItemSlot.RING);
		group.setQuantityFilter(true);
		group.setQuantityComparison(Comparison.EQUAL);
		group.setQuantityValue(1);

		assertEquals(group, HighlightGroup.fromExportString(gson, group.toExportString(gson)));
	}
}
