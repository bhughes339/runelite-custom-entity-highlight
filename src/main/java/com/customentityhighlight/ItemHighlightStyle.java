package com.customentityhighlight;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * A way an item group draws its items. A group can use any combination of them.
 */
@Getter
@RequiredArgsConstructor
public enum ItemHighlightStyle
{
	// A square around the item's slot, using the group's width
	SQUARE_OUTLINE("Square outline"),
	// An outline around the item's sprite
	ITEM_OUTLINE("Item outline"),
	// A line under the item's slot, using the group's width
	ITEM_UNDERLINE("Item underline"),
	// The item's sprite filled with the fill color
	ITEM_FILL("Item fill");

	private final String name;

	@Override
	public String toString()
	{
		return name;
	}
}
