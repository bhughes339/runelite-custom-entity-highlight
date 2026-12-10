package com.customentityhighlight;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Rectangle;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import lombok.Value;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.WidgetItemOverlay;
import net.runelite.client.util.ImageUtil;

/**
 * Highlights matching items in the inventory and the bank, for groups that turn either on.
 * Each item group draws any of a square around the item's slot, an outline around its sprite, a line under it, and
 * its sprite filled in.
 */
class CustomEntityHighlightItemOverlay extends WidgetItemOverlay
{
	private final CustomEntityHighlightPlugin plugin;
	private final ItemManager itemManager;

	// Item sprites filled with a color, for the Item fill style; the item manager already caches outlines
	private final Cache<FillKey, Image> fillCache = CacheBuilder.newBuilder()
		.maximumSize(256)
		.expireAfterAccess(1, TimeUnit.MINUTES)
		.build();

	@Inject
	private CustomEntityHighlightItemOverlay(CustomEntityHighlightPlugin plugin, ItemManager itemManager)
	{
		this.plugin = plugin;
		this.itemManager = itemManager;
		// The inventory, including its versions beside the bank, shops, the Grand Exchange and deposit boxes
		showOnInventory();
		showOnBank();
	}

	@Override
	public void renderItemOverlay(Graphics2D graphics, int itemId, WidgetItem widgetItem)
	{
		BitSet matches = plugin.getItemMatchingGroups(itemId);
		if (matches == null)
		{
			return;
		}

		boolean inBank = isBankItem(widgetItem);
		List<HighlightGroup> groups = plugin.getGroups();
		for (int i = matches.nextSetBit(0); i >= 0; i = matches.nextSetBit(i + 1))
		{
			HighlightGroup group = groups.get(i);
			// Switched-off groups are still counted, so the panel can show what they would highlight
			if ((inBank ? group.isHighlightBank() : group.isHighlightInventory())
				&& plugin.passesItemFilters(group, itemId, widgetItem.getQuantity()))
			{
				plugin.countHighlighted(i);
				if (group.isEnabled())
				{
					renderItem(graphics, itemId, widgetItem, group);
				}
			}
		}
	}

	/**
	 * Draws each of the group's styles: the fill first, so the outlines are drawn over it.
	 */
	private void renderItem(Graphics2D graphics, int itemId, WidgetItem widgetItem, HighlightGroup group)
	{
		Rectangle bounds = widgetItem.getCanvasBounds();
		int quantity = widgetItem.getQuantity();
		if (group.hasItemStyle(ItemHighlightStyle.ITEM_FILL))
		{
			graphics.drawImage(getFillImage(itemId, quantity, group.getAreaFillColorValue()), bounds.x, bounds.y, null);
		}
		if (group.hasItemStyle(ItemHighlightStyle.ITEM_OUTLINE))
		{
			graphics.drawImage(itemManager.getItemOutline(itemId, quantity, group.getHighlightColorValue()),
				bounds.x, bounds.y, null);
		}
		if (group.hasItemStyle(ItemHighlightStyle.ITEM_UNDERLINE))
		{
			// Just below the slot, leaving a pixel's gap so it doesn't touch the sprite
			graphics.setColor(group.getHighlightColorValue());
			graphics.fillRect(bounds.x, bounds.y + bounds.height + 1, bounds.width, group.getBorderWidth());
		}
		if (group.hasItemStyle(ItemHighlightStyle.SQUARE_OUTLINE))
		{
			graphics.setColor(group.getHighlightColorValue());
			graphics.setStroke(new BasicStroke(group.getBorderWidth()));
			graphics.draw(bounds);
		}
	}

	private Image getFillImage(int itemId, int quantity, Color color)
	{
		FillKey key = new FillKey(itemId, quantity, color.getRGB());
		Image image = fillCache.getIfPresent(key);
		if (image == null)
		{
			// Overlays render on the client thread, so the sprite is made straight away rather than loaded later
			image = ImageUtil.fillImage(itemManager.getImage(itemId, quantity, false), color);
			fillCache.put(key, image);
		}
		return image;
	}

	/**
	 * Whether the item is in the bank's or group storage's item grid, rather than an inventory.
	 */
	private static boolean isBankItem(WidgetItem widgetItem)
	{
		Widget widget = widgetItem.getWidget();
		int id = widget != null ? widget.getId() : -1;
		return id == InterfaceID.Bankmain.ITEMS || id == InterfaceID.SharedBank.ITEMS;
	}

	void clearCache()
	{
		fillCache.invalidateAll();
	}

	@Value
	private static class FillKey
	{
		int itemId;
		int quantity;
		int rgb;
	}
}
