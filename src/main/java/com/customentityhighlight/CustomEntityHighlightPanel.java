package com.customentityhighlight;

import com.google.gson.Gson;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.swing.AbstractButton;
import javax.swing.DefaultListSelectionModel;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListCellRenderer;
import javax.swing.ScrollPaneConstants;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.text.JTextComponent;
import net.runelite.client.config.Keybind;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.ColorJButton;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.components.colorpicker.RuneliteColorPicker;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.SwingUtil;

/**
 * Side panel for adding, removing, reordering and editing highlight groups. Shows a list of every group, or one
 * group's settings after its Edit button is clicked. Holds its own copies of the groups and saves the whole list
 * after every change.
 */
class CustomEntityHighlightPanel extends PluginPanel
{
	// Slightly lighter than the group cards, so fields and buttons stand out from them
	private static final Color CONTROL_BACKGROUND = ColorScheme.DARK_GRAY_COLOR;
	private static final Color DELETE_FOREGROUND = ColorScheme.PROGRESS_ERROR_COLOR;
	// Width and height of the icon-only buttons
	private static final int ICON_BUTTON_SIZE = 20;
	// Space between an additional filter's switch and its title
	private static final int FILTER_GAP = 6;
	// FlatLaf's client property for a component's minimum width, which it otherwise sets for dropdowns and spinners
	private static final String MINIMUM_WIDTH_PROPERTY = "JComponent.minimumWidth";
	// FlatLaf client property and value for a button with no border or background until hovered
	private static final String BUTTON_TYPE = "JButton.buttonType";
	private static final String FLAT_BUTTON_TYPE = "toolBarButton";
	// RuneLite's look and feel is FlatLaf, which draws a checkbox's box from these style keys rather than its background
	private static final String CHECKBOX_STYLE = String.format("icon.background: #%1$06x; icon.selectedBackground: #%1$06x",
		CONTROL_BACKGROUND.getRGB() & 0xFFFFFF);
	// The item style list has the control background, so its checkboxes use the card's darker color to stand out
	private static final String CELL_CHECKBOX_STYLE = String.format("icon.background: #%1$06x; icon.selectedBackground: #%1$06x",
		ColorScheme.DARKER_GRAY_COLOR.getRGB() & 0xFFFFFF);

	// The same icons RuneLite's plugin list and profile panel use
	private static final ImageIcon SWITCH_ON_ICON;
	private static final ImageIcon SWITCH_OFF_ICON;
	private static final ImageIcon EDIT_ICON = loadIcon("edit_icon.png");
	private static final ImageIcon DUPLICATE_ICON = loadIcon("duplicate_icon.png");
	private static final ImageIcon DELETE_ICON = loadIcon("delete_icon.png");
	private static final ImageIcon EXPORT_ICON = loadIcon("export_icon.png");
	private static final ImageIcon BACK_ICON = loadIcon("back_icon.png");

	static
	{
		BufferedImage on = ImageUtil.loadImageResource(CustomEntityHighlightPanel.class, "switcher_on.png");
		SWITCH_ON_ICON = new ImageIcon(on);
		// As RuneLite makes its own: grey, darker, and with the knob on the left
		SWITCH_OFF_ICON = new ImageIcon(ImageUtil.flipImage(
			ImageUtil.luminanceScale(ImageUtil.grayscaleImage(on), 0.61f), true, false));
	}

	private final CustomEntityHighlightPlugin plugin;
	private final ColorPickerManager colorPickerManager;
	private final Gson gson;

	private List<HighlightGroup> groups;
	// Index of the group whose settings are showing, or -1 for the list of groups
	private int editing = -1;
	// How many entities or items each group highlights, by group index, from the plugin
	private int[] highlightCounts = new int[0];
	// Shows the edited group's count; null in the list view
	private JLabel countLabel;

	@Inject
	private CustomEntityHighlightPanel(CustomEntityHighlightPlugin plugin, ColorPickerManager colorPickerManager, Gson gson)
	{
		this.plugin = plugin;
		this.colorPickerManager = colorPickerManager;
		this.gson = gson;

		setLayout(new BorderLayout());
		setBorder(new EmptyBorder(10, 10, 10, 10));

		rebuild();
	}

	private static ImageIcon loadIcon(String name)
	{
		return new ImageIcon(ImageUtil.loadImageResource(CustomEntityHighlightPanel.class, name));
	}

	/**
	 * Reloads the groups from config and recreates the list, or the settings of the group being edited.
	 */
	void rebuild()
	{
		groups = plugin.readSavedGroups();
		if (editing >= groups.size())
		{
			// The group is gone, e.g. after switching profiles
			editing = -1;
		}

		removeAll();
		countLabel = null;
		add(editing >= 0 ? createEditView(groups.get(editing)) : createListView(), BorderLayout.CENTER);
		revalidate();
		repaint();
	}

	/**
	 * Shows the settings of the group at this index, or the list of groups for -1, scrolled to the top.
	 */
	private void showView(int index)
	{
		editing = index;
		rebuild();
		SwingUtilities.invokeLater(() -> scrollRectToVisible(new Rectangle(0, 0, 1, 1)));
	}

	private void save()
	{
		plugin.saveGroups(groups);
	}

	/**
	 * Updates how many entities or items each group highlights, by group index.
	 */
	void setHighlightCounts(int[] counts)
	{
		highlightCounts = counts;
		updateCountLabel();
	}

	private void updateCountLabel()
	{
		if (countLabel == null || editing < 0 || editing >= groups.size())
		{
			return;
		}

		HighlightGroup group = groups.get(editing);
		int count = editing < highlightCounts.length ? highlightCounts[editing] : 0;
		String things = group.isItemHighlight() ? (count == 1 ? "item" : "items") : (count == 1 ? "entity" : "entities");
		countLabel.setText(group.isEnabled()
			? count + " " + things + " currently highlighted"
			: "Off: " + count + " " + things + " would be highlighted");
	}

	/**
	 * Returns the toggle keybind that the key event presses, or null if no group's does.
	 */
	Keybind findToggleKeybind(KeyEvent e)
	{
		for (HighlightGroup group : groups)
		{
			Keybind keybind = group.getToggleKeybind();
			if (keybind.matches(e))
			{
				return keybind;
			}
		}
		return null;
	}

	/**
	 * Turns every group with this toggle keybind on or off. Each group flips separately, so groups sharing a keybind
	 * can swap with each other.
	 */
	void toggleGroups(Keybind keybind)
	{
		for (HighlightGroup group : groups)
		{
			if (group.getToggleKeybind().equals(keybind))
			{
				group.setEnabled(!group.isEnabled());
			}
		}
		save();
		rebuild();
	}

	/**
	 * Adds a Names entry on a new line, or removes it, for the group at this index, if it is still a group of the
	 * given type. Does nothing if the entry is already listed or already gone.
	 */
	void setNameListed(int index, HighlightType type, String entry, boolean listed)
	{
		if (index >= groups.size() || groups.get(index).getTypeOrDefault() != type)
		{
			// The groups changed since the menu was opened
			return;
		}

		HighlightGroup group = groups.get(index);
		String names = listed ? GroupMatcher.addEntry(group.getEntityNames(), entry)
			: GroupMatcher.removeEntry(group.getEntityNames(), entry);
		if (!names.equals(group.getEntityNames()))
		{
			group.setEntityNames(names);
			save();
			rebuild();
		}
	}

	/**
	 * Adds the group on the clipboard, if it holds one exported by {@link #exportGroup}.
	 */
	private void importGroup()
	{
		String text;
		try
		{
			text = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
		}
		catch (UnsupportedFlavorException | IOException | IllegalStateException e)
		{
			text = null;
		}

		HighlightGroup group = HighlightGroup.fromExportString(gson, text);
		if (group == null)
		{
			JOptionPane.showMessageDialog(this, "The clipboard doesn't contain an exported highlight.",
				"Import highlight", JOptionPane.WARNING_MESSAGE);
			return;
		}

		groups.add(group);
		save();
		rebuild();
	}

	private void exportGroup(HighlightGroup group)
	{
		Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(group.toExportString(gson)), null);
		JOptionPane.showMessageDialog(this, "Copied the highlight \"" + group.getName() + "\" to the clipboard. "
			+ "Use the Import button at the top of the panel to add it.", "Export highlight", JOptionPane.INFORMATION_MESSAGE);
	}

	/**
	 * Adds a copy of the group, with every setting, just below it, and opens the copy's settings.
	 */
	private void duplicateGroup(int index)
	{
		HighlightGroup copy = gson.fromJson(gson.toJson(groups.get(index)), HighlightGroup.class);
		copy.setName(copy.getName() + " (copy)");
		groups.add(index + 1, copy);
		save();
		showView(index + 1);
	}

	private void deleteGroup(int index)
	{
		int confirm = JOptionPane.showConfirmDialog(this,
			"Delete the highlight \"" + groups.get(index).getName() + "\"?", "Delete highlight", JOptionPane.YES_NO_OPTION);
		if (confirm == JOptionPane.YES_OPTION)
		{
			groups.remove(index);
			save();
			rebuild();
		}
	}

	/**
	 * The default view: a title with a menu to add highlights, then the object highlights and the item highlights,
	 * each under its own heading.
	 */
	private JPanel createListView()
	{
		JPanel view = new JPanel(new BorderLayout(0, 8));

		JPanel header = new JPanel(new BorderLayout(4, 0));
		JLabel title = new JLabel("Custom Entity Highlight");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		header.add(title, BorderLayout.CENTER);

		JButton importButton = iconButton(new ImportIcon());
		importButton.setToolTipText("Import a highlight copied with a highlight's Export button");
		importButton.addActionListener(e -> importGroup());
		header.add(importButton, BorderLayout.EAST);
		view.add(header, BorderLayout.NORTH);

		JPanel sections = new JPanel(new DynamicGridLayout(0, 1, 0, 10));
		sections.add(createSection("Object Highlights", false));
		sections.add(createSection("Item Highlights", true));
		view.add(sections, BorderLayout.CENTER);
		return view;
	}

	/**
	 * A heading with a button to add a group of its kind, and the rows of the object groups, or of the item groups.
	 */
	private JPanel createSection(String heading, boolean items)
	{
		JPanel section = new JPanel(new DynamicGridLayout(0, 1, 0, 4));

		JPanel header = new JPanel(new BorderLayout(4, 0));
		JLabel title = new JLabel(heading);
		title.setFont(FontManager.getRunescapeSmallFont());
		title.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		header.add(title, BorderLayout.CENTER);

		JButton add = iconButton(new PlusIcon());
		add.setToolTipText(items ? "Add an item highlight, for items in the inventory and the bank"
			: "Add an object highlight, for NPCs and objects in the game world");
		add.addActionListener(e -> addGroup(items ? HighlightGroup.newItemGroup() : new HighlightGroup()));
		header.add(add, BorderLayout.EAST);
		section.add(header);

		boolean empty = true;
		for (int i = 0; i < groups.size(); i++)
		{
			if (groups.get(i).isItemHighlight() == items)
			{
				section.add(createGroupRow(groups.get(i), i));
				empty = false;
			}
		}

		if (empty)
		{
			JLabel hint = new JLabel(items ? "No item highlights. Click + to add one." : "No object highlights. Click + to add one.");
			hint.setFont(FontManager.getRunescapeSmallFont());
			hint.setForeground(ColorScheme.MEDIUM_GRAY_COLOR);
			section.add(hint);
		}
		return section;
	}

	/**
	 * Adds a new group at the end of the list and opens its settings.
	 */
	private void addGroup(HighlightGroup group)
	{
		groups.add(group);
		save();
		showView(groups.size() - 1);
	}

	/**
	 * A group's row in the list: an on/off switch, its name, and buttons to edit, duplicate and delete it.
	 * Right-clicking it offers the rest of the group's actions, and double-clicking edits it.
	 */
	private JPanel createGroupRow(HighlightGroup group, int index)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(new EmptyBorder(5, 8, 5, 6));

		// Long names are cut off with "...", so the tooltip shows the whole name
		JLabel name = new JLabel(group.getName());
		name.setToolTipText(group.getName());
		Color nameColor = name.getForeground();
		name.setForeground(group.isEnabled() ? nameColor : ColorScheme.MEDIUM_GRAY_COLOR);
		row.add(name, BorderLayout.CENTER);

		JToggleButton enabled = switchButton(group, selected ->
			name.setForeground(selected ? nameColor : ColorScheme.MEDIUM_GRAY_COLOR));
		row.add(enabled, BorderLayout.WEST);

		JButton edit = rowButton(EDIT_ICON, "Edit this highlight's settings");
		edit.addActionListener(e -> showView(index));
		JButton duplicate = rowButton(DUPLICATE_ICON, "Duplicate this highlight");
		duplicate.addActionListener(e -> duplicateGroup(index));
		JButton delete = rowButton(DELETE_ICON, "Delete this highlight");
		delete.addActionListener(e -> deleteGroup(index));

		JPanel actions = new JPanel(new GridLayout(1, 3, 2, 0));
		actions.setOpaque(false);
		actions.add(edit);
		actions.add(duplicate);
		actions.add(delete);
		row.add(actions, BorderLayout.EAST);

		JPopupMenu menu = new JPopupMenu();
		JMenuItem editItem = new JMenuItem("Edit");
		editItem.addActionListener(e -> showView(index));
		menu.add(editItem);
		JMenuItem duplicateItem = new JMenuItem("Duplicate");
		duplicateItem.addActionListener(e -> duplicateGroup(index));
		menu.add(duplicateItem);
		JMenuItem exportItem = new JMenuItem("Export");
		exportItem.setToolTipText("Copy this highlight to the clipboard, to share or import later");
		exportItem.addActionListener(e -> exportGroup(group));
		menu.add(exportItem);
		menu.addSeparator();

		// Groups move past the neighbouring group of their own kind, so within their section of the list
		int previous = neighbour(index, -1);
		int next = neighbour(index, 1);
		JMenuItem up = new JMenuItem("Move up");
		up.setToolTipText("Later highlights draw on top");
		up.setEnabled(previous >= 0);
		up.addActionListener(e -> moveGroup(index, previous));
		menu.add(up);
		JMenuItem down = new JMenuItem("Move down");
		down.setToolTipText("Later highlights draw on top");
		down.setEnabled(next >= 0);
		down.addActionListener(e -> moveGroup(index, next));
		menu.add(down);
		menu.addSeparator();

		JMenuItem deleteItem = new JMenuItem("Delete");
		deleteItem.setForeground(DELETE_FOREGROUND);
		deleteItem.addActionListener(e -> deleteGroup(index));
		menu.add(deleteItem);

		MouseAdapter rowMouse = new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				showMenu(e);
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				showMenu(e);
			}

			@Override
			public void mouseClicked(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2)
				{
					showView(index);
				}
			}

			private void showMenu(MouseEvent e)
			{
				// Which of press or release opens a menu depends on the platform
				if (e.isPopupTrigger())
				{
					menu.show(e.getComponent(), e.getX(), e.getY());
				}
			}
		};
		row.addMouseListener(rowMouse);
		// The name has a tooltip, so it takes the mouse events over the row behind it
		name.addMouseListener(rowMouse);
		return row;
	}

	/**
	 * One group's settings, with a Back button to return to the list.
	 */
	private JPanel createEditView(HighlightGroup group)
	{
		JPanel view = new JPanel(new BorderLayout(0, 8));

		// Top bar: Back on the left; the on/off switch and Export on the right
		JPanel topBar = new JPanel(new BorderLayout(4, 0));
		JButton back = new JButton("Back", BACK_ICON);
		back.setFocusPainted(false);
		back.putClientProperty(BUTTON_TYPE, FLAT_BUTTON_TYPE);
		back.setFont(FontManager.getRunescapeBoldFont());
		back.setForeground(Color.WHITE);
		back.setIconTextGap(6);
		back.setToolTipText("Back to all highlights");
		back.addActionListener(e -> showView(-1));
		topBar.add(back, BorderLayout.WEST);

		JButton export = rowButton(EXPORT_ICON, "Export: copy this highlight to the clipboard, to share or import later");
		export.addActionListener(e -> exportGroup(group));
		JPanel topActions = new JPanel(new BorderLayout(6, 0));
		topActions.add(switchButton(group, selected -> updateCountLabel()), BorderLayout.WEST);
		topActions.add(export, BorderLayout.EAST);
		topBar.add(topActions, BorderLayout.EAST);
		view.add(topBar, BorderLayout.NORTH);

		JPanel card = new JPanel(new BorderLayout());
		card.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		// Narrower at the sides, so the widest row, Items, fits beside the labels
		card.setBorder(new EmptyBorder(6, 5, 6, 5));

		countLabel = new JLabel();
		countLabel.setFont(FontManager.getRunescapeSmallFont());
		countLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		countLabel.setBorder(new EmptyBorder(0, 0, 6, 0));
		countLabel.setToolTipText(group.isItemHighlight()
			? "Items in the inventory and bank that this highlight matches, while they're open, after its filters"
			: "NPCs and objects around you that this highlight matches, including any off screen");
		updateCountLabel();
		card.add(countLabel, BorderLayout.NORTH);

		// Matching and appearance settings
		JPanel body = new JPanel(new GridBagLayout());
		body.setOpaque(false);
		int row = 0;

		JTextField name = new JTextField(group.getName());
		name.setToolTipText("The highlight's name, shown in the list");
		onCommit(name, text ->
		{
			// A blank name keeps the old one
			if (text.trim().isEmpty())
			{
				name.setText(group.getName());
			}
			else
			{
				group.setName(text.trim());
			}
		});
		addRow(body, row++, "Name", name);

		if (group.isItemHighlight())
		{
			addItemSettings(body, row, group);
		}
		else
		{
			addObjectSettings(body, row, group);
		}
		card.add(body, BorderLayout.CENTER);

		lightenControls(card);
		view.add(card, BorderLayout.CENTER);
		return view;
	}

	/**
	 * Adds an object group's matching and appearance settings to the edit view's grid, starting at the given row.
	 */
	private void addObjectSettings(JPanel body, int row, HighlightGroup group)
	{
		JTextArea options = entryList(group.getMenuOptions());
		onCommit(options, group::setMenuOptions);
		showInvalidEntries(options, "Right-click menu options, e.g. \"bank, collect\", or one per line. "
			+ "Use * as a wildcard, or /regex/. Start with - to exclude, e.g. \"-pickpocket\".");
		addRow(body, row++, "Options", scrollable(options));

		JTextArea names = entryList(group.getEntityNames());
		onCommit(names, group::setEntityNames);
		showInvalidEntries(names, "NPC or object names, e.g. \"banker, *chest\", or one per line. "
			+ "Use * as a wildcard, or /regex/. Start with - to exclude, e.g. \"-bank booth\".");
		addRow(body, row++, "Names", scrollable(names));

		// Each box gets its own width rather than an equal share, so "Objects" isn't cut off
		JPanel targets = new JPanel(new BorderLayout(2, 0));
		targets.setOpaque(false);
		targets.add(checkBox("NPCs", group.isHighlightNpcs(), group::setHighlightNpcs), BorderLayout.WEST);
		targets.add(checkBox("Objects", group.isHighlightObjects(), group::setHighlightObjects), BorderLayout.CENTER);
		addRow(body, row++, "Highlight", targets);

		JComboBox<HighlightStyle> style = new JComboBox<>(HighlightStyle.values());
		style.setSelectedItem(group.getStyleOrDefault());
		style.setToolTipText("<html>Outline: traces the model<br>Hull: border around the model<br>"
			+ "Area: model filled in, no border<br>Clickbox: the exact area you can click<br>Tile: the tiles it stands on<br>"
			+ "True tile: an NPC's actual tiles, which its model lags behind while walking<br>"
			+ "None: no highlight, only the label if labels are shown</html>");
		style.addActionListener(e ->
		{
			group.setStyle((HighlightStyle) style.getSelectedItem());
			save();
		});
		addRow(body, row++, "Style", style);

		addRow(body, row++, "Color", colorButton("Highlight color", group.getHighlightColorValue(),
			color -> group.setHighlightColor(color.getRGB())));
		addRow(body, row++, "Fill", colorButton("Fill color", group.getFillColorValue(),
			color -> group.setFillColor(color.getRGB())));

		JButton advancedToggle = addAdvancedHeader(body, row++);
		List<JComponent> advanced = new ArrayList<>();

		advanced.addAll(addRow(body, row++, "Width", spinner(group.getBorderWidth(), HighlightGroup.MIN_BORDER_WIDTH,
			HighlightGroup.MAX_BORDER_WIDTH, group::setBorderWidth)));
		advanced.addAll(addRow(body, row++, "Feather", spinner(group.getOutlineFeather(), 0,
			HighlightGroup.MAX_OUTLINE_FEATHER, group::setOutlineFeather)));

		JCheckBox interactable = checkBox("Interactable only", group.isInteractableOnly(), group::setInteractableOnly);
		interactable.setToolTipText("<html>Only highlight NPCs and objects you can interact with: ones that have "
			+ "a right-click<br>option other than Examine, e.g. skipping decorative bank booths and other "
			+ "players' pets.</html>");
		advanced.addAll(addRow(body, row++, "", interactable));

		JCheckBox swap = checkBox("Swap left-click", group.isSwapLeftClick(), group::setSwapLeftClick);
		swap.setToolTipText("<html>Make the option matched by the first matching Options entry the left-click "
			+ "option<br>for matched NPCs and objects. Names entries aren't used.</html>");
		advanced.addAll(addRow(body, row++, "", swap));

		advanced.add(addWideRow(body, row++, sectionTitle("Label")));
		JCheckBox showLabels = checkBox(null, group.isShowNames(), group::setShowNames);
		showLabels.setToolTipText("Draw a label on each highlighted NPC and object");
		advanced.addAll(addRow(body, row++, "Show", showLabels));

		JTextField customLabel = new JTextField(group.getCustomLabel());
		customLabel.setToolTipText("<html>Text shown when Value is Custom. Leave blank to show the entity's name.<br>"
			+ "$1 to $9 show what a matching regex entry's groups captured, and $0 the whole matched text.<br>"
			+ "{name}, {level}, {index}, {hp}, {hp%} and {size} show an NPC's name, combat level, scene index,<br>"
			+ "health, health percent and size in tiles. Health shows only while its health bar does.<br>"
			+ "Objects only have {name}.</html>");
		customLabel.setEnabled(group.getLabelSourceOrDefault() == LabelSource.CUSTOM);
		onCommit(customLabel, text -> group.setCustomLabel(text.trim()));

		JComboBox<LabelSource> labelSource = new JComboBox<>(LabelSource.values());
		labelSource.setSelectedItem(group.getLabelSourceOrDefault());
		labelSource.setToolTipText("<html>Text drawn when labels are shown<br>Name: the NPC or object name<br>"
			+ "Match: the option the first matching Options entry matched, or else the name<br>Custom: the text below</html>");
		labelSource.addActionListener(e ->
		{
			LabelSource selected = (LabelSource) labelSource.getSelectedItem();
			group.setLabelSource(selected);
			customLabel.setEnabled(selected == LabelSource.CUSTOM);
			save();
		});
		advanced.addAll(addRow(body, row++, "Value", labelSource));
		advanced.addAll(addRow(body, row++, "Text", customLabel));

		JComboBox<LabelPosition> labelPosition = new JComboBox<>(LabelPosition.values());
		labelPosition.setSelectedItem(group.getLabelPositionOrDefault());
		labelPosition.setToolTipText("Where the label is drawn: above the model, at its middle, or below it");
		labelPosition.addActionListener(e ->
		{
			group.setLabelPosition((LabelPosition) labelPosition.getSelectedItem());
			save();
		});
		advanced.addAll(addRow(body, row++, "Position", labelPosition));

		// Unchecked, labels use the highlight color and the button is only kept for when it's checked again
		ColorJButton labelColor = colorButton("Label color", group.getLabelColorValue(),
			color -> group.setLabelColor(color.getRGB()));
		labelColor.setEnabled(group.isUseLabelColor());
		JCheckBox useLabelColor = checkBox(null, group.isUseLabelColor(), selected ->
		{
			group.setUseLabelColor(selected);
			labelColor.setEnabled(selected);
		});
		String labelColorTip = "Draw labels in their own color instead of the highlight color";
		useLabelColor.setToolTipText(labelColorTip);
		labelColor.setToolTipText(labelColorTip);
		JPanel labelColorRow = new JPanel(new BorderLayout(4, 0));
		labelColorRow.setOpaque(false);
		labelColorRow.add(useLabelColor, BorderLayout.WEST);
		labelColorRow.add(labelColor, BorderLayout.CENTER);
		advanced.addAll(addRow(body, row++, "Color", labelColorRow));

		addKeybindRows(body, row, group, advanced);
		bindAdvancedToggle(group, advancedToggle, advanced);
	}

	/**
	 * Adds the Advanced title, whose button is set up by {@link #bindAdvancedToggle} to show and hide the rows
	 * after it. Those rows stay in the same grid so their labels line up with the rows above. The title uses the
	 * regular font, a step up from the rows' small font.
	 */
	private JButton addAdvancedHeader(JPanel body, int row)
	{
		JPanel header = new JPanel(new BorderLayout(2, 0));
		header.setOpaque(false);
		header.setBorder(new EmptyBorder(4, 0, 0, 0));
		JButton toggle = iconButton(null);
		header.add(toggle, BorderLayout.WEST);
		JLabel title = new JLabel("Advanced");
		title.setFont(FontManager.getRunescapeFont());
		title.setForeground(Color.WHITE);
		header.add(title, BorderLayout.CENTER);
		addWideRow(body, row, header);
		return toggle;
	}

	/**
	 * Makes the Advanced title's button show and hide the advanced rows, which start as the group last left them.
	 */
	private void bindAdvancedToggle(HighlightGroup group, JButton toggle, List<JComponent> advanced)
	{
		Runnable showAdvanced = () ->
		{
			for (JComponent component : advanced)
			{
				component.setVisible(group.isAdvancedExpanded());
			}
			toggle.setIcon(new ChevronIcon(group.isAdvancedExpanded()));
			toggle.setToolTipText(group.isAdvancedExpanded() ? "Hide advanced settings" : "Show advanced settings");
		};
		showAdvanced.run();
		toggle.addActionListener(e ->
		{
			group.setAdvancedExpanded(!group.isAdvancedExpanded());
			showAdvanced.run();
			revalidate();
			repaint();
			save();
		});
	}

	/**
	 * Adds the Keybinds title and the toggle keybind's row, at this row and the next, to the advanced rows.
	 */
	private void addKeybindRows(JPanel body, int row, HighlightGroup group, List<JComponent> advanced)
	{
		advanced.add(addWideRow(body, row++, sectionTitle("Keybinds")));

		JButton toggleKey = keybindButton(group.getToggleKeybind(), group::setToggleKeybind);
		toggleKey.setToolTipText("<html>Press this in game to turn the highlight on or off.<br>Click, then press a key "
			+ "or combination, e.g. Ctrl+H. Clicking clears it.<br>Plain keys are also caught while typing in chat.</html>");
		advanced.addAll(addRow(body, row, "Toggle", toggleKey));
	}

	/**
	 * The title of a section within a group's settings, e.g. Label or Additional Filters.
	 */
	private static JLabel sectionTitle(String text)
	{
		JLabel title = new JLabel(text);
		title.setFont(FontManager.getRunescapeFont());
		title.setForeground(Color.WHITE);
		title.setBorder(new EmptyBorder(6, 0, 0, 0));
		return title;
	}

	/**
	 * Adds an item group's matching and appearance settings to the edit view's grid, starting at the given row.
	 */
	private void addItemSettings(JPanel body, int row, HighlightGroup group)
	{
		JTextArea options = entryList(group.getMenuOptions());
		onCommit(options, group::setMenuOptions);
		showInvalidEntries(options, "Item options, e.g. \"eat, drink\", or one per line. "
			+ "Use * as a wildcard, or /regex/. Start with - to exclude, e.g. \"-wield\".");
		addRow(body, row++, "Options", scrollable(options));

		JTextArea names = entryList(group.getEntityNames());
		onCommit(names, group::setEntityNames);
		showInvalidEntries(names, "Item names, e.g. \"shark, *potion*\", or one per line. "
			+ "Use * as a wildcard, or /regex/. Start with - to exclude. Noted items and bank placeholders "
			+ "match as the item itself.");
		addRow(body, row++, "Names", scrollable(names));

		JPanel locations = new JPanel(new BorderLayout(2, 0));
		locations.setOpaque(false);
		locations.add(checkBox("Inventory", group.isHighlightInventory(), group::setHighlightInventory), BorderLayout.WEST);
		locations.add(checkBox("Bank", group.isHighlightBank(), group::setHighlightBank), BorderLayout.CENTER);
		locations.setToolTipText("<html>Where to highlight matching items. Inventory also covers the inventory<br>"
			+ "beside the bank, shops, the Grand Exchange and deposit boxes.</html>");
		addRow(body, row++, "Show in", locations);

		JList<ItemHighlightStyle> styles = styleList(group);
		styles.setToolTipText("<html>Click to turn each style on or off; any combination can be used.<br>"
			+ "Square outline: a square around the item's slot, using Width<br>"
			+ "Item outline: an outline around the item<br>Item underline: a line under the item, using Width<br>"
			+ "Item fill: the item filled in with the Fill color</html>");
		addRow(body, row++, "Style", styles);

		addRow(body, row++, "Color", colorButton("Highlight color", group.getHighlightColorValue(),
			color -> group.setHighlightColor(color.getRGB())));
		addRow(body, row++, "Fill", colorButton("Fill color", group.getFillColorValue(),
			color -> group.setFillColor(color.getRGB())));
		JButton advancedToggle = addAdvancedHeader(body, row++);
		List<JComponent> advanced = new ArrayList<>();

		JSpinner width = spinner(group.getBorderWidth(), HighlightGroup.MIN_BORDER_WIDTH,
			HighlightGroup.MAX_BORDER_WIDTH, group::setBorderWidth);
		width.setToolTipText("How thick the square outline and the underline are");
		advanced.addAll(addRow(body, row++, "Width", width));

		// Additional filters, each off until its switch is turned on
		advanced.add(addWideRow(body, row++, sectionTitle("Additional Filters")));

		advanced.add(addWideRow(body, row++, filter("Price",
			"<html>Only highlight items whose price, for one item, compares this way.<br>GE: Grand Exchange price; "
				+ "HA: high alchemy value; Highest: the higher of the two.<br>Untradeable items have a GE price of 0.</html>",
			group.isPriceFilter(), group::setPriceFilter,
			// All three don't fit on one row
			comboBox(PriceSource.values(), group.getPriceSourceOrDefault(), group::setPriceSource),
			comboBox(Comparison.values(), group.getPriceComparisonOrDefault(), group::setPriceComparison),
			numberSpinner(group.getPriceValue(), group::setPriceValue))));

		advanced.add(addWideRow(body, row++, filter("Equipment slot",
			"<html>Only highlight items worn in this slot.<br>Any: every item that can be equipped.</html>",
			group.isSlotFilter(), group::setSlotFilter, null,
			comboBox(ItemSlot.values(), group.getItemSlotOrDefault(), group::setItemSlot))));

		advanced.add(addWideRow(body, row++, filter("Quantity",
			"<html>Only highlight stacks whose quantity compares this way.<br>Items that don't stack have a quantity "
				+ "of 1, and bank placeholders 0.</html>",
			group.isQuantityFilter(), group::setQuantityFilter, null,
			comboBox(Comparison.values(), group.getQuantityComparisonOrDefault(), group::setQuantityComparison),
			numberSpinner(group.getQuantityValue(), group::setQuantityValue))));

		addKeybindRows(body, row, group, advanced);
		bindAdvancedToggle(group, advancedToggle, advanced);
	}

	/**
	 * A list of the item styles where clicking a style turns it on or off, so any combination can be chosen
	 * without holding Ctrl.
	 */
	private JList<ItemHighlightStyle> styleList(HighlightGroup group)
	{
		JList<ItemHighlightStyle> list = new JList<>(ItemHighlightStyle.values());
		list.setSelectionModel(new ToggleSelectionModel());
		list.setVisibleRowCount(ItemHighlightStyle.values().length);
		list.setFont(FontManager.getRunescapeSmallFont());
		list.setCellRenderer(new StyleCellRenderer());
		for (int i = 0; i < ItemHighlightStyle.values().length; i++)
		{
			if (group.hasItemStyle(ItemHighlightStyle.values()[i]))
			{
				list.addSelectionInterval(i, i);
			}
		}
		list.addListSelectionListener(e ->
		{
			if (!e.getValueIsAdjusting())
			{
				group.setItemStyles(new ArrayList<>(list.getSelectedValuesList()));
				save();
			}
		});
		return list;
	}

	/**
	 * RuneLite's on/off switch for a group, which also calls back with the new state, e.g. to grey out its name.
	 */
	private JToggleButton switchButton(HighlightGroup group, Consumer<Boolean> onChange)
	{
		return switchToggle(group.isEnabled(), "highlight", selected ->
		{
			group.setEnabled(selected);
			onChange.accept(selected);
		});
	}

	/**
	 * RuneLite's on/off switch, which saves after calling back with each new state.
	 */
	private JToggleButton switchToggle(boolean selected, String what, Consumer<Boolean> onChange)
	{
		JToggleButton button = new JToggleButton(SWITCH_OFF_ICON, selected);
		button.setSelectedIcon(SWITCH_ON_ICON);
		SwingUtil.removeButtonDecorations(button);
		button.setPreferredSize(new Dimension(SWITCH_ON_ICON.getIconWidth(), ICON_BUTTON_SIZE));
		Runnable updateTooltip = () -> button.setToolTipText((button.isSelected() ? "Turn this " + what + " off" : "Turn this " + what + " on"));
		updateTooltip.run();
		button.addActionListener(e ->
		{
			updateTooltip.run();
			onChange.accept(button.isSelected());
			save();
		});
		return button;
	}

	/**
	 * One of an item group's additional filters: a switch and a title, with the filter's controls below them,
	 * which are only enabled while the switch is on. A title control, if given, goes at the right of the title,
	 * for a filter with more controls than fit on one row.
	 */
	private JPanel filter(String title, String tooltip, boolean on, Consumer<Boolean> setter, JComponent titleControl,
		JComponent... controls)
	{
		JPanel filter = new JPanel(new BorderLayout(0, 2));
		filter.setOpaque(false);

		JPanel controlRow = new JPanel(new GridBagLayout());
		controlRow.setOpaque(false);
		// Lined up with the title, beside the switch
		controlRow.setBorder(new EmptyBorder(0, SWITCH_ON_ICON.getIconWidth() + FILTER_GAP, 0, 0));
		GridBagConstraints c = new GridBagConstraints();
		c.fill = GridBagConstraints.HORIZONTAL;
		for (int i = 0; i < controls.length; i++)
		{
			boolean last = i == controls.length - 1;
			c.gridx = i;
			// The last control, the number or the only dropdown, takes the remaining width
			c.weightx = last ? 1 : 0;
			c.insets = new Insets(0, 0, 0, last ? 0 : 2);
			controls[i].setToolTipText(tooltip);
			controlRow.add(controls[i], c);
		}

		if (titleControl != null)
		{
			titleControl.setToolTipText(tooltip);
		}
		Consumer<Boolean> enableControls = enabled ->
		{
			for (JComponent control : controls)
			{
				control.setEnabled(enabled);
			}
			if (titleControl != null)
			{
				titleControl.setEnabled(enabled);
			}
		};
		enableControls.accept(on);

		JPanel head = new JPanel(new BorderLayout(FILTER_GAP, 0));
		head.setOpaque(false);
		head.add(switchToggle(on, "filter", selected ->
		{
			setter.accept(selected);
			enableControls.accept(selected);
		}), BorderLayout.WEST);
		JLabel label = new JLabel(title);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setToolTipText(tooltip);
		head.add(label, BorderLayout.CENTER);
		if (titleControl != null)
		{
			head.add(titleControl, BorderLayout.EAST);
		}

		filter.add(head, BorderLayout.NORTH);
		filter.add(controlRow, BorderLayout.CENTER);
		return filter;
	}

	private <E> JComboBox<E> comboBox(E[] values, E selected, Consumer<E> setter)
	{
		JComboBox<E> comboBox = new JComboBox<>(values);
		comboBox.setSelectedItem(selected);
		fitToContents(comboBox);
		comboBox.addActionListener(e ->
		{
			setter.accept(comboBox.getItemAt(comboBox.getSelectedIndex()));
			save();
		});
		return comboBox;
	}

	/**
	 * A spinner for a whole number of 0 or more, narrow enough to share a row with dropdowns.
	 */
	private JSpinner numberSpinner(int value, Consumer<Integer> setter)
	{
		JSpinner spinner = spinner(value, 0, Integer.MAX_VALUE, setter);
		// Its default width fits the largest allowed number, which leaves no room for anything beside it
		((JSpinner.DefaultEditor) spinner.getEditor()).getTextField().setColumns(4);
		fitToContents(spinner);
		return spinner;
	}

	/**
	 * Lets a dropdown or spinner be as narrow as its contents, rather than the look and feel's minimum width,
	 * so several fit on one row of the panel.
	 */
	private static void fitToContents(JComponent component)
	{
		component.putClientProperty(MINIMUM_WIDTH_PROPERTY, 0);
	}

	/**
	 * An icon-only button without decorations, like the buttons in RuneLite's profile list.
	 */
	private static JButton rowButton(Icon icon, String tooltip)
	{
		JButton button = new JButton(icon);
		SwingUtil.removeButtonDecorations(button);
		button.setToolTipText(tooltip);
		Dimension size = new Dimension(icon.getIconWidth() + 2, ICON_BUTTON_SIZE);
		button.setPreferredSize(size);
		button.setMinimumSize(size);
		return button;
	}

	/**
	 * Gives the text fields, lists, dropdowns, spinners, buttons and checkboxes in a card the lighter control background,
	 * including the parts inside dropdowns and spinners. Color buttons and flat icon buttons are left as they are.
	 */
	private static void lightenControls(Container container)
	{
		for (Component component : container.getComponents())
		{
			// Color buttons show their color, and flat buttons and switches have no background
			if (component instanceof ColorJButton || isSwitch(component)
				|| (component instanceof JComponent && FLAT_BUTTON_TYPE.equals(((JComponent) component).getClientProperty(BUTTON_TYPE))))
			{
				continue;
			}

			if (component instanceof JCheckBox)
			{
				((JCheckBox) component).putClientProperty("FlatLaf.style", CHECKBOX_STYLE);
			}
			else if (component instanceof JTextComponent || component instanceof JComboBox
				|| component instanceof JSpinner || component instanceof AbstractButton || component instanceof JList)
			{
				component.setBackground(CONTROL_BACKGROUND);
			}

			if (component instanceof Container)
			{
				lightenControls((Container) component);
			}
		}
	}

	private static boolean isSwitch(Component component)
	{
		return component instanceof JToggleButton && ((JToggleButton) component).getSelectedIcon() == SWITCH_ON_ICON;
	}

	/**
	 * Returns the index of the nearest group before (-1) or after (1) the given one that is of the same type,
	 * or -1 if there is none.
	 */
	private int neighbour(int index, int direction)
	{
		boolean items = groups.get(index).isItemHighlight();
		for (int i = index + direction; i >= 0 && i < groups.size(); i += direction)
		{
			if (groups.get(i).isItemHighlight() == items)
			{
				return i;
			}
		}
		return -1;
	}

	/**
	 * Moves a group to just before (moving up) or just after (moving down) the group at the target index.
	 */
	private void moveGroup(int from, int to)
	{
		groups.add(to, groups.remove(from));
		save();
		rebuild();
	}

	/**
	 * Adds a labelled row and returns its label and component, e.g. to hide them together.
	 */
	private static List<JComponent> addRow(JPanel body, int row, String label, JComponent component)
	{
		GridBagConstraints c = new GridBagConstraints();
		c.gridy = row;
		c.insets = new Insets(1, 0, 1, 0);
		c.anchor = GridBagConstraints.WEST;

		c.gridx = 0;
		c.ipadx = 4;
		JLabel jLabel = new JLabel(label);
		jLabel.setFont(FontManager.getRunescapeSmallFont());
		body.add(jLabel, c);

		c.gridx = 1;
		c.ipadx = 0;
		c.weightx = 1;
		c.fill = GridBagConstraints.HORIZONTAL;
		body.add(component, c);
		return Arrays.asList(jLabel, component);
	}

	/**
	 * Adds a row whose component spans both the label and component columns, and returns the component.
	 */
	private static JComponent addWideRow(JPanel body, int row, JComponent component)
	{
		GridBagConstraints c = new GridBagConstraints();
		c.gridy = row;
		c.gridx = 0;
		c.gridwidth = 2;
		c.insets = new Insets(1, 0, 1, 0);
		c.weightx = 1;
		c.fill = GridBagConstraints.HORIZONTAL;
		body.add(component, c);
		return component;
	}

	/**
	 * A three-row text area for a list of entries, where Enter starts a new line.
	 */
	private static JTextArea entryList(String text)
	{
		// One column keeps the preferred width small so the area fills the row instead of widening the panel
		JTextArea area = new JTextArea(text, 3, 1);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		return area;
	}

	private static JScrollPane scrollable(JTextArea area)
	{
		JScrollPane scrollPane = new JScrollPane(area, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
			ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		// GridBagLayout shrinks every row to its minimum size when any row is too wide for the panel, which would
		// otherwise collapse the area to nothing
		scrollPane.setMinimumSize(new Dimension(0, scrollPane.getPreferredSize().height));
		return scrollPane;
	}

	/**
	 * Saves a text component's value when the user leaves it, or presses Enter in a single-line field.
	 */
	private void onCommit(JTextComponent field, Consumer<String> setter)
	{
		Runnable commit = () ->
		{
			setter.accept(field.getText());
			save();
		};
		if (field instanceof JTextField)
		{
			((JTextField) field).addActionListener(e -> commit.run());
		}
		field.addFocusListener(new FocusAdapter()
		{
			@Override
			public void focusLost(FocusEvent e)
			{
				commit.run();
			}
		});
	}

	/**
	 * Shows the field's text in red, with the errors as its tooltip, while it has a regex that doesn't compile.
	 * Checked now and whenever the user leaves the field.
	 */
	private static void showInvalidEntries(JTextArea field, String tooltip)
	{
		Color foreground = field.getForeground();
		Runnable check = () ->
		{
			List<String> errors = GroupMatcher.invalidEntries(field.getText());
			field.setForeground(errors.isEmpty() ? foreground : ColorScheme.PROGRESS_ERROR_COLOR);
			field.setToolTipText(errors.isEmpty() ? tooltip : "Invalid regex, ignored: " + String.join("; ", errors));
		};
		check.run();
		field.addFocusListener(new FocusAdapter()
		{
			@Override
			public void focusLost(FocusEvent e)
			{
				check.run();
			}
		});
	}

	private JCheckBox checkBox(String text, boolean selected, Consumer<Boolean> setter)
	{
		JCheckBox checkBox = new JCheckBox(text, selected);
		checkBox.setOpaque(false);
		checkBox.setFocusPainted(false);
		checkBox.addActionListener(e ->
		{
			setter.accept(checkBox.isSelected());
			save();
		});
		return checkBox;
	}

	private JSpinner spinner(int value, int min, int max, Consumer<Integer> setter)
	{
		JSpinner spinner = new JSpinner(new SpinnerNumberModel(Math.max(min, Math.min(max, value)), min, max, 1));
		spinner.addChangeListener(e ->
		{
			setter.accept((Integer) spinner.getValue());
			save();
		});
		return spinner;
	}

	/**
	 * A button that clears the keybind when clicked, then records the next key or combination pressed while it has focus.
	 */
	private JButton keybindButton(Keybind initial, Consumer<Keybind> setter)
	{
		JButton button = new JButton(initial.toString());
		button.setFocusPainted(false);
		// Lets Tab be bound instead of moving focus
		button.setFocusTraversalKeysEnabled(false);
		Consumer<Keybind> set = keybind ->
		{
			button.setText(keybind.toString());
			setter.accept(keybind);
			save();
		};
		// A mouse listener rather than an action listener, so Space can be bound
		button.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseReleased(MouseEvent e)
			{
				if (e.getButton() == MouseEvent.BUTTON1)
				{
					set.accept(Keybind.NOT_SET);
				}
			}
		});
		button.addKeyListener(new KeyAdapter()
		{
			@Override
			public void keyPressed(KeyEvent e)
			{
				set.accept(new Keybind(e));
			}
		});
		return button;
	}

	/**
	 * A square button showing only an icon, with no border or background until hovered.
	 */
	private static JButton iconButton(Icon icon)
	{
		JButton button = new JButton(icon);
		button.setFocusPainted(false);
		button.putClientProperty(BUTTON_TYPE, FLAT_BUTTON_TYPE);
		Dimension size = new Dimension(ICON_BUTTON_SIZE, ICON_BUTTON_SIZE);
		button.setPreferredSize(size);
		button.setMinimumSize(size);
		return button;
	}

	private ColorJButton colorButton(String title, Color initial, Consumer<Color> setter)
	{
		ColorJButton button = new ColorJButton(ColorUtil.colorToAlphaHexCode(initial), initial);
		button.setFocusPainted(false);
		button.addActionListener(e ->
		{
			RuneliteColorPicker picker = colorPickerManager.create(SwingUtilities.windowForComponent(this),
				button.getColor(), title, false);
			picker.setLocationRelativeTo(button);
			picker.setOnColorChange(color ->
			{
				button.setColor(color);
				button.setText(ColorUtil.colorToAlphaHexCode(color));
				setter.accept(color);
				save();
			});
			picker.setVisible(true);
		});
		return button;
	}

	/**
	 * A list selection where clicking a row turns it on or off, rather than selecting only it.
	 */
	private static class ToggleSelectionModel extends DefaultListSelectionModel
	{
		// Whether the current click has already toggled a row, so dragging across rows doesn't toggle each one
		private boolean toggled;

		@Override
		public void setSelectionInterval(int index0, int index1)
		{
			if (!toggled)
			{
				if (isSelectedIndex(index0))
				{
					super.removeSelectionInterval(index0, index1);
				}
				else
				{
					super.addSelectionInterval(index0, index1);
				}
			}
			// A mouse press toggles once until it's released; each key press toggles on its own
			toggled = getValueIsAdjusting();
		}

		@Override
		public void setValueIsAdjusting(boolean isAdjusting)
		{
			if (!isAdjusting)
			{
				toggled = false;
			}
			super.setValueIsAdjusting(isAdjusting);
		}
	}

	/**
	 * Draws each item style as a checkbox, so it's clear that any number can be chosen.
	 */
	private static class StyleCellRenderer extends JCheckBox implements ListCellRenderer<ItemHighlightStyle>
	{
		private StyleCellRenderer()
		{
			setOpaque(true);
			putClientProperty("FlatLaf.style", CELL_CHECKBOX_STYLE);
		}

		@Override
		public Component getListCellRendererComponent(JList<? extends ItemHighlightStyle> list, ItemHighlightStyle value,
			int index, boolean isSelected, boolean cellHasFocus)
		{
			setText(value.toString());
			setSelected(isSelected);
			setFont(list.getFont());
			setBackground(list.getBackground());
			setForeground(list.getForeground());
			return this;
		}
	}

	/**
	 * An arrow pointing into a box that is open on its left, like the Material Design "import" icon.
	 * The counterpart of the Export icon, which has an arrow leaving a box.
	 */
	private static class ImportIcon implements Icon
	{
		private static final int SIZE = 16;
		private static final float STROKE = 1.8f;
		// White, like the bundled Export icon
		private static final Color COLOR = Color.WHITE;

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(c.isEnabled() ? COLOR : ColorScheme.MEDIUM_GRAY_COLOR);
			g2.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g2.translate(x, y);

			// The box: top, right and bottom sides, open on the left where the arrow enters
			Path2D.Float box = new Path2D.Float();
			box.moveTo(7f, 2.5f);
			box.lineTo(13.5f, 2.5f);
			box.lineTo(13.5f, 13.5f);
			box.lineTo(7f, 13.5f);
			g2.draw(box);

			// The arrow, from outside the box to its middle
			g2.draw(new Line2D.Float(1.5f, 8f, 10f, 8f));
			Path2D.Float head = new Path2D.Float();
			head.moveTo(7f, 5f);
			head.lineTo(10f, 8f);
			head.lineTo(7f, 11f);
			g2.draw(head);
			g2.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return SIZE;
		}

		@Override
		public int getIconHeight()
		{
			return SIZE;
		}
	}

	/**
	 * A green plus sign with rounded ends.
	 */
	private static class PlusIcon implements Icon
	{
		private static final int SIZE = 12;
		private static final float STROKE = 2.5f;
		private static final Color COLOR = ColorScheme.PROGRESS_COMPLETE_COLOR;

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(c.isEnabled() ? COLOR : ColorScheme.MEDIUM_GRAY_COLOR);
			g2.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g2.translate(x, y);

			// Inset by half the stroke, so the rounded ends stay inside the icon
			float inset = STROKE / 2;
			float middle = SIZE / 2f;
			g2.draw(new Line2D.Float(middle, inset, middle, SIZE - inset));
			g2.draw(new Line2D.Float(inset, middle, SIZE - inset, middle));
			g2.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return SIZE;
		}

		@Override
		public int getIconHeight()
		{
			return SIZE;
		}
	}

	/**
	 * A chevron pointing down when expanded or right when collapsed, drawn in the button's text color.
	 */
	private static class ChevronIcon implements Icon
	{
		private static final int SIZE = 9;

		private final boolean expanded;

		private ChevronIcon(boolean expanded)
		{
			this.expanded = expanded;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(c.isEnabled() ? c.getForeground() : ColorScheme.MEDIUM_GRAY_COLOR);
			g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g2.translate(x, y);

			Path2D.Float chevron = new Path2D.Float();
			if (expanded)
			{
				chevron.moveTo(1f, 2.5f);
				chevron.lineTo(4.5f, 6.5f);
				chevron.lineTo(8f, 2.5f);
			}
			else
			{
				chevron.moveTo(2.5f, 1f);
				chevron.lineTo(6.5f, 4.5f);
				chevron.lineTo(2.5f, 8f);
			}
			g2.draw(chevron);
			g2.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return SIZE;
		}

		@Override
		public int getIconHeight()
		{
			return SIZE;
		}
	}
}
