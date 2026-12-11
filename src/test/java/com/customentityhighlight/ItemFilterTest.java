package com.customentityhighlight;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import net.runelite.api.EquipmentInventorySlot;
import org.junit.Test;

public class ItemFilterTest
{
	@Test
	public void comparisonsCompareTheValueWithTheTarget()
	{
		assertTrue(Comparison.LESS.test(99, 100));
		assertFalse(Comparison.LESS.test(100, 100));
		assertTrue(Comparison.LESS_OR_EQUAL.test(100, 100));
		assertFalse(Comparison.LESS_OR_EQUAL.test(101, 100));
		assertTrue(Comparison.EQUAL.test(100, 100));
		assertFalse(Comparison.EQUAL.test(101, 100));
		assertTrue(Comparison.GREATER.test(101, 100));
		assertFalse(Comparison.GREATER.test(100, 100));
		assertTrue(Comparison.GREATER_OR_EQUAL.test(100, 100));
		assertFalse(Comparison.GREATER_OR_EQUAL.test(99, 100));
	}

	@Test
	public void comparisonsHandlePricesAboveIntRange()
	{
		assertTrue(Comparison.GREATER.test(3_000_000_000L, Integer.MAX_VALUE));
	}

	@Test
	public void anySlotAcceptsEverySlot()
	{
		for (EquipmentInventorySlot slot : EquipmentInventorySlot.values())
		{
			assertTrue(ItemSlot.ANY.accepts(slot.getSlotIdx()));
		}
	}

	@Test
	public void slotsAcceptOnlyTheirOwnSlot()
	{
		assertTrue(ItemSlot.NECK.accepts(EquipmentInventorySlot.AMULET.getSlotIdx()));
		assertTrue(ItemSlot.HANDS.accepts(EquipmentInventorySlot.GLOVES.getSlotIdx()));
		assertFalse(ItemSlot.HEAD.accepts(EquipmentInventorySlot.BODY.getSlotIdx()));
		assertFalse(ItemSlot.RING.accepts(EquipmentInventorySlot.WEAPON.getSlotIdx()));
	}
}
