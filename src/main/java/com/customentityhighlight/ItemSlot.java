package com.customentityhighlight;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.EquipmentInventorySlot;

/**
 * The equipment slot an item's slot filter requires. Any accepts every item that can be equipped.
 */
@Getter
@RequiredArgsConstructor
public enum ItemSlot
{
	ANY("Any", null),
	HEAD("Head", EquipmentInventorySlot.HEAD),
	CAPE("Cape", EquipmentInventorySlot.CAPE),
	NECK("Neck", EquipmentInventorySlot.AMULET),
	AMMO("Ammo", EquipmentInventorySlot.AMMO),
	WEAPON("Weapon", EquipmentInventorySlot.WEAPON),
	BODY("Body", EquipmentInventorySlot.BODY),
	SHIELD("Shield", EquipmentInventorySlot.SHIELD),
	LEGS("Legs", EquipmentInventorySlot.LEGS),
	HANDS("Hands", EquipmentInventorySlot.GLOVES),
	FEET("Feet", EquipmentInventorySlot.BOOTS),
	RING("Ring", EquipmentInventorySlot.RING);

	private final String name;
	// Null for Any
	private final EquipmentInventorySlot slot;

	/**
	 * Whether an equippable item that goes in the given slot index passes this filter.
	 */
	boolean accepts(int slotIdx)
	{
		return slot == null || slot.getSlotIdx() == slotIdx;
	}

	@Override
	public String toString()
	{
		return name;
	}
}
