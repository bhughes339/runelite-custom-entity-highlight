package com.customentityhighlight;

import java.util.Arrays;
import java.util.function.Function;
import java.util.regex.MatchResult;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class GroupMatcherTest
{
	private static final String[] BANKER_ACTIONS = {"Talk-to", "Bank", "Collect", null, null};
	private static final Function<LabelVariable, String> NO_VARIABLES = variable -> null;

	private static GroupMatcher matcher(String options, String names)
	{
		HighlightGroup group = new HighlightGroup();
		group.setMenuOptions(options);
		group.setEntityNames(names);
		return GroupMatcher.of(group);
	}

	@Test
	public void matchesMenuOptions()
	{
		assertTrue(matcher("bank", "").matches("Banker", BANKER_ACTIONS));
		assertTrue(matcher("coll*", "").matches("Banker", BANKER_ACTIONS));
		assertFalse(matcher("ban", "").matches("Banker", BANKER_ACTIONS));
	}

	@Test
	public void matchesNames()
	{
		assertTrue(matcher("", "banker").matches("Banker", null));
		assertTrue(matcher("", "*chest").matches("<col=ffff>Bank chest</col>", null));
		assertFalse(matcher("", "bank").matches("Banker", null));
	}

	@Test
	public void wildcardNameIgnoresUnnamedDefinitions()
	{
		assertFalse(matcher("", "*").matches("null", null));
	}

	@Test
	public void wildcardsTreatRegexCharactersLiterally()
	{
		assertTrue(matcher("", "rune (p++)*").matches("Rune (p++) dagger", null));
		assertFalse(matcher("", "bank.").matches("Banks", null));
	}

	@Test
	public void matchesRegexes()
	{
		assertTrue(matcher("/coll(ect)?/", "").matches("Banker", BANKER_ACTIONS));
		assertTrue(matcher("", "/(iron|steel) rocks/").matches("<col=ffff>Steel rocks</col>", null));
		assertFalse(matcher("", "/(iron|steel) rocks/").matches("Coal rocks", null));
		// Regexes must match the whole text, like wildcards
		assertFalse(matcher("", "/bank/").matches("Banker", null));
	}

	@Test
	public void regexesCanContainCommas()
	{
		assertEquals(Arrays.asList("/a{2,3}/", "bank", "/x,y/"), GroupMatcher.splitEntries(" /a{2,3}/ , bank,, /x,y/"));
		assertTrue(matcher("", "/ba{1,2}nker/, chest").matches("Banker", null));
	}

	@Test
	public void newlinesSeparateEntries()
	{
		assertEquals(Arrays.asList("bank", "/x,y/", "chest", "banker"),
			GroupMatcher.splitEntries("bank\n/x,y/\r\n\nchest, banker\n"));
	}

	@Test
	public void reportsFirstMatchedText()
	{
		// Entries are checked in the order written, options before names, and the entity's own text is returned
		assertEquals("Collect", matcher("talk, coll*, bank", "banker").matchedText("Banker", BANKER_ACTIONS));
		assertEquals("Banker", matcher("pickpocket", "chest, /bank.*/").matchedText("Banker", BANKER_ACTIONS));
		assertEquals("Bank", matcher("bank", "").matchedText("Banker", new String[]{"<col=ff0000>Bank</col>"}));
		assertEquals("Banker", matcher("", "banker").matchedText("<col=ffff00>Banker</col>", null));
		assertNull(matcher("steal", "chest").matchedText("Banker", BANKER_ACTIONS));
	}

	@Test
	public void expandsLabelReferences()
	{
		MatchResult rocks = matcher("", "/(iron|steel) (rocks)/").match("<col=ffff>Steel rocks</col>", null);
		assertEquals("Steel ore", GroupMatcher.expandLabel("$1 ore", rocks, NO_VARIABLES));
		assertEquals("rocks: Steel rocks", GroupMatcher.expandLabel("$2: $0", rocks, NO_VARIABLES));
		// $12 is group 1 then a literal 2, and groups the entry doesn't have are left as written
		assertEquals("Steel2 $3", GroupMatcher.expandLabel("$12 $3", rocks, NO_VARIABLES));

		// Groups that captured nothing give nothing
		MatchResult optional = matcher("/coll(ect)?(-all)?/", "").match("Banker", BANKER_ACTIONS);
		assertEquals("ect", GroupMatcher.expandLabel("$1$2", optional, NO_VARIABLES));

		// Entries that aren't regexes only have $0
		MatchResult wildcard = matcher("", "bank*").match("Banker", null);
		assertEquals("Banker $1", GroupMatcher.expandLabel("$0 $1", wildcard, NO_VARIABLES));

		// Without a match, references are left as written
		assertEquals("$1 ore", GroupMatcher.expandLabel("$1 ore", null, NO_VARIABLES));

		assertTrue(GroupMatcher.hasLabelReferences("$1 ore"));
		assertFalse(GroupMatcher.hasLabelReferences("$ ore"));
	}

	@Test
	public void expandsLabelVariables()
	{
		Function<LabelVariable, String> guard = variable ->
		{
			switch (variable)
			{
				case NAME:
					return "Guard";
				case LEVEL:
					return "21";
				case HEALTH_PERCENT:
					return "50%";
				default:
					// No value, e.g. health while no health bar is showing
					return null;
			}
		};

		assertEquals("Guard (lvl 21) 50%", GroupMatcher.expandLabel("{name} (lvl {level}) {hp%}", null, guard));
		// Keys ignore case, variables without a value give nothing, and unknown variables are left as written
		assertEquals("Guard  {foo} {}", GroupMatcher.expandLabel("{NAME} {hp} {foo} {}", null, guard));

		// Variables and references mix
		MatchResult rocks = matcher("", "/(iron|steel) (rocks)/").match("Steel rocks", null);
		assertEquals("Steel: Guard", GroupMatcher.expandLabel("$1: {name}", rocks, guard));

		assertTrue(GroupMatcher.hasLabelVariables("hp: {hp%}"));
		assertFalse(GroupMatcher.hasLabelVariables("{foo} $1"));
		assertFalse(GroupMatcher.hasLabelReferences("{name}"));
	}

	@Test
	public void findsFirstMatchingOption()
	{
		// Entries are tried in the order written; for each, the earliest matching option wins
		String[] options = {"Talk-to", null, "Bank", "Bank-all", "Collect"};
		assertEquals(4, matcher("coll*, bank*", "").firstMatchingOption(options));
		assertEquals(2, matcher("pickpocket, bank*", "").firstMatchingOption(options));
		assertEquals(-1, matcher("steal", "banker").firstMatchingOption(options));
	}

	@Test
	public void interactableOnlySkipsEntitiesWithoutOptions()
	{
		HighlightGroup group = new HighlightGroup();
		group.setEntityNames("bank booth");
		GroupMatcher any = GroupMatcher.of(group);
		group.setInteractableOnly(true);
		GroupMatcher interactable = GroupMatcher.of(group);

		String[] none = {null, "", "<col=ff0000></col>", null, null};
		assertTrue(any.matches("Bank booth", none, true));
		assertFalse(interactable.matches("Bank booth", none, true));
		assertFalse(interactable.matches("Bank booth", null, true));
		assertTrue(interactable.matches("Bank booth", new String[]{null, "Bank", null}, true));
		// NPCs the game won't let you click don't count, even with options
		assertFalse(interactable.matches("Bank booth", BANKER_ACTIONS, false));
		// Changing the setting changes which entities match, so the plugin rescans
		assertFalse(any.equals(interactable));
	}

	@Test
	public void ignoresInvalidRegexes()
	{
		GroupMatcher matcher = matcher("", "/bank(/, banker");
		assertTrue(matcher.matches("Banker", null));
		assertFalse(matcher.matches("Bank(", null));
		assertEquals(1, GroupMatcher.invalidEntries("/bank(/, banker").size());
		assertTrue(GroupMatcher.invalidEntries("/bank/, bank(").isEmpty());
	}

	@Test
	public void exclusionsPreventMatches()
	{
		// An exclusion in either list stops a match from the other
		assertFalse(matcher("bank", "-banker").matches("Banker", BANKER_ACTIONS));
		assertTrue(matcher("bank", "-banker").matches("Bank chest", new String[]{"Bank"}));
		assertFalse(matcher("-talk*", "bank*").matches("Banker", BANKER_ACTIONS));
		assertTrue(matcher("-talk*", "bank*").matches("Bank chest", new String[]{"Bank"}));
		assertNull(matcher("bank, collect", "- /bank.*/").matchedText("Banker", BANKER_ACTIONS));
		// Exclusions alone match nothing
		assertFalse(matcher("-steal", "-chest").matches("Banker", BANKER_ACTIONS));
		// A lone hyphen is literal
		assertTrue(matcher("", "-").matches("-", null));
	}

	@Test
	public void excludedRegexesCanContainCommas()
	{
		assertEquals(Arrays.asList("-/a{2,3}/", "- /x,y/", "bank"), GroupMatcher.splitEntries("-/a{2,3}/, - /x,y/, bank"));
		assertFalse(matcher("bank", "-/ba{1,2}nker/").matches("Banker", BANKER_ACTIONS));
		assertEquals(1, GroupMatcher.invalidEntries("-/bank(/, -banker").size());
	}

	@Test
	public void matchesIfAnyListMatches()
	{
		GroupMatcher matcher = matcher("collect", "banker");
		assertTrue(matcher.matches("Banker", null));
		assertTrue(matcher.matches("Rock", BANKER_ACTIONS));
		assertFalse(matcher.matches("Rock", new String[]{"Mine"}));
	}

	@Test
	public void sameEntriesGiveEqualMatchers()
	{
		assertTrue(matcher("bank, collect", "banker").equals(matcher(" bank ,collect", "banker")));
	}

	@Test
	public void groupTypeIsPartOfTheMatcher()
	{
		HighlightGroup objects = new HighlightGroup();
		objects.setEntityNames("shark");
		HighlightGroup items = HighlightGroup.newItemGroup();
		items.setEntityNames("shark");

		// Turning a group into an item group must clear the plugin's cached matches
		assertFalse(GroupMatcher.of(objects).equals(GroupMatcher.of(items)));
		assertFalse(GroupMatcher.of(objects).isItemHighlight());
		assertTrue(GroupMatcher.of(items).isItemHighlight());
	}

	@Test
	public void literalEntriesMatchOnlyTheirName()
	{
		assertEquals("Banker", GroupMatcher.literalEntry("Banker"));
		assertEquals("Super restore(4)", GroupMatcher.literalEntry("Super restore(4)"));

		// Names that would be read as a list, wildcard, exclusion or regex are escaped
		String[] names = {"Bob, the cat", "Star*", "-Ghost", "/slash/", "a/, b"};
		for (String name : names)
		{
			String entry = GroupMatcher.literalEntry(name);
			GroupMatcher matcher = matcher("", entry);
			assertEquals(name, Arrays.asList(entry), GroupMatcher.splitEntries(entry));
			assertTrue(name, matcher.matches(name, null));
			assertFalse(name, matcher.matches(name + "x", null));
		}
		assertFalse(matcher("", GroupMatcher.literalEntry("Star*")).matches("Starfish", null));
	}

	@Test
	public void addsEntriesOnNewLines()
	{
		assertEquals("Banker", GroupMatcher.addEntry("", "Banker"));
		assertEquals("Banker", GroupMatcher.addEntry(null, "Banker"));
		assertEquals("bank booth\nBanker", GroupMatcher.addEntry("bank booth", "Banker"));
		assertEquals("bank booth, chest\nBanker", GroupMatcher.addEntry("bank booth, chest,\n", "Banker"));
		// Already listed, in any case
		assertEquals("banker, chest", GroupMatcher.addEntry("banker, chest", "Banker"));
	}

	@Test
	public void removesEntriesKeepingTheRest()
	{
		assertEquals("a, c", GroupMatcher.removeEntry("a, b, c", "B"));
		assertEquals("a", GroupMatcher.removeEntry("a, b", "b"));
		assertEquals("b", GroupMatcher.removeEntry("a\nb", "a"));
		assertEquals("a\nc", GroupMatcher.removeEntry("a\nb\nc", "b"));
		assertEquals("", GroupMatcher.removeEntry("b", "b"));
		assertEquals("a\nc", GroupMatcher.removeEntry("a\n/b\\, x/\nc", "/b\\, x/"));
		// Every copy goes, and other entries are left alone
		assertEquals("a", GroupMatcher.removeEntry("b, a, b", "b"));
		assertEquals("a, b*", GroupMatcher.removeEntry("a, b*", "b"));
	}
}
