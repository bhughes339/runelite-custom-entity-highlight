package com.customentityhighlight;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.awt.Color;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import lombok.Data;
import net.runelite.client.config.Keybind;

/**
 * Which NPCs and objects to highlight (by menu option or name) and how to highlight them.
 * Saved to config as JSON, so colors are stored as ARGB ints.
 */
@Data
class HighlightGroup
{
	static final int MIN_BORDER_WIDTH = 1;
	static final int MAX_BORDER_WIDTH = 10;
	static final int MAX_OUTLINE_FEATHER = 4;
	// Used by the Area style when the fill color is fully transparent
	private static final int AREA_FALLBACK_ALPHA = 50;
	// Left out of export strings; imported groups use the defaults. The keybind is the user's own choice,
	// so an imported group doesn't take a key they already use.
	private static final String[] NOT_EXPORTED_FIELDS = {"enabled", "collapsed", "advancedExpanded",
		"toggleKeyCode", "toggleModifiers"};

	private String name = "New highlight";
	private boolean enabled = true;
	// Whether the panel hides this group's settings
	private boolean collapsed = false;
	// Whether the panel shows this group's advanced settings
	private boolean advancedExpanded = false;
	// Comma-separated lists; an entity matches if any entry in any list matches
	private String menuOptions = "";
	private String entityNames = "";
	private boolean highlightNpcs = true;
	private boolean highlightObjects = true;
	// Whether matching items are highlighted in the inventory and in the bank
	private boolean highlightInventory = false;
	private boolean highlightBank = false;
	// Skips NPCs and objects that can't be clicked or have no options besides Examine
	private boolean interactableOnly = false;
	// Moves the option matched by the first matching menuOptions entry to left-click
	private boolean swapLeftClick = false;
	private HighlightStyle style = HighlightStyle.OUTLINE;
	private int highlightColor = Color.CYAN.getRGB();
	private int fillColor = new Color(0, 255, 255, 20).getRGB();
	private int borderWidth = 2;
	private int outlineFeather = 0;
	private boolean showNames = false;
	private LabelSource labelSource = LabelSource.NAME;
	// Text shown when labelSource is CUSTOM; blank uses the entity's name
	private String customLabel = "";
	private LabelPosition labelPosition = LabelPosition.ABOVE;
	// Whether labels are drawn in labelColor; otherwise they use highlightColor
	private boolean useLabelColor = false;
	private int labelColor = Color.WHITE.getRGB();
	// Keybind that turns the group on and off in game, stored as Keybind's parts
	private int toggleKeyCode = KeyEvent.VK_UNDEFINED;
	private int toggleModifiers = 0;

	Color getHighlightColorValue()
	{
		return new Color(highlightColor, true);
	}

	Color getFillColorValue()
	{
		return new Color(fillColor, true);
	}

	/**
	 * The color the Area style fills with: the fill color, or a translucent highlight color if the fill is fully transparent.
	 */
	Color getAreaFillColorValue()
	{
		Color fill = getFillColorValue();
		if (fill.getAlpha() > 0)
		{
			return fill;
		}
		Color color = getHighlightColorValue();
		return new Color(color.getRed(), color.getGreen(), color.getBlue(), AREA_FALLBACK_ALPHA);
	}

	Color getLabelColorValue()
	{
		return new Color(labelColor, true);
	}

	HighlightStyle getStyleOrDefault()
	{
		// Null if the saved style no longer exists
		return style != null ? style : HighlightStyle.OUTLINE;
	}

	/**
	 * Encodes the group as Base64 JSON, for sharing as text. Panel state and the toggle keybind aren't included.
	 */
	String toExportString(Gson gson)
	{
		JsonObject json = gson.toJsonTree(this).getAsJsonObject();
		for (String field : NOT_EXPORTED_FIELDS)
		{
			json.remove(field);
		}
		return Base64.getEncoder().encodeToString(gson.toJson(json).getBytes(StandardCharsets.UTF_8));
	}

	/**
	 * Decodes a group from {@link #toExportString}. Whitespace is ignored. Returns null if the text isn't a group.
	 * Panel state and the toggle keybind are reset to defaults, including in strings exported before they were left out.
	 */
	static HighlightGroup fromExportString(Gson gson, String text)
	{
		if (text == null)
		{
			return null;
		}

		try
		{
			byte[] json = Base64.getDecoder().decode(text.replaceAll("\\s", ""));
			HighlightGroup group = gson.fromJson(new String(json, StandardCharsets.UTF_8), HighlightGroup.class);
			if (group != null)
			{
				group.setEnabled(true);
				group.setCollapsed(false);
				group.setAdvancedExpanded(false);
				group.setToggleKeybind(Keybind.NOT_SET);
			}
			return group;
		}
		catch (IllegalArgumentException | JsonParseException e)
		{
			// Not Base64, or not a group's JSON
			return null;
		}
	}

	Keybind getToggleKeybind()
	{
		return new Keybind(toggleKeyCode, toggleModifiers);
	}

	void setToggleKeybind(Keybind keybind)
	{
		toggleKeyCode = keybind.getKeyCode();
		toggleModifiers = keybind.getModifiers();
	}

	LabelSource getLabelSourceOrDefault()
	{
		// Null if the saved label source no longer exists
		return labelSource != null ? labelSource : LabelSource.NAME;
	}

	LabelPosition getLabelPositionOrDefault()
	{
		// Null if the saved label position no longer exists
		return labelPosition != null ? labelPosition : LabelPosition.ABOVE;
	}
}
