package com.customentityhighlight;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class CustomEntityHighlightOverlayTest
{
	@Test
	public void healthPercentRoundsUp()
	{
		assertEquals(100, CustomEntityHighlightOverlay.healthPercent(30, 30));
		assertEquals(50, CustomEntityHighlightOverlay.healthPercent(15, 30));
		// Any health left shows at least 1%
		assertEquals(1, CustomEntityHighlightOverlay.healthPercent(1, 255));
		assertEquals(0, CustomEntityHighlightOverlay.healthPercent(0, 30));
		// No health bar showing
		assertEquals(-1, CustomEntityHighlightOverlay.healthPercent(-1, -1));
	}

	@Test
	public void estimatesHealthFromBar()
	{
		assertEquals(100, CustomEntityHighlightOverlay.estimateHealth(30, 30, 100));
		assertEquals(50, CustomEntityHighlightOverlay.estimateHealth(15, 30, 100));
		assertEquals(0, CustomEntityHighlightOverlay.estimateHealth(0, 30, 100));
		// A sliver of bar is a little health, not none
		assertEquals(2, CustomEntityHighlightOverlay.estimateHealth(1, 30, 100));
		// When every point of health has its own fill, the estimate is exact
		for (int health = 1; health <= 30; health++)
		{
			assertEquals(health, CustomEntityHighlightOverlay.estimateHealth(health, 30, 30));
		}
		assertEquals(-1, CustomEntityHighlightOverlay.estimateHealth(-1, -1, 100));
	}
}
