package forge.screens.home.sanctioned;

import javax.swing.JPanel;

import forge.deckchooser.FDeckChooser;
import forge.gamemodes.match.GameLobby;
import forge.gamemodes.match.LocalLobby;
import forge.gui.framework.DragCell;
import forge.gui.framework.DragTab;
import forge.gui.framework.EDocID;
import forge.screens.home.EMenuGroup;
import forge.screens.home.IVSubmenu;
import forge.screens.home.VHomeUI;
import forge.screens.home.VLobby;
import forge.util.Localizer;
import net.miginfocom.swing.MigLayout;

/**
 * Assembles Swing components of constructed submenu singleton.
 *
 * <br><br><i>(V at beginning of class name denotes a view class.)</i>
 *
 */
public enum VSubmenuConstructed implements IVSubmenu<CSubmenuConstructed> {

    SINGLETON_INSTANCE;
    final Localizer localizer = Localizer.getInstance();
    // Fields used with interface IVDoc
    private DragCell parentCell;
    private final DragTab tab = new DragTab(localizer.getMessage("lblConstructedMode"));
    private final GameLobby lobby = new LocalLobby();
    private final VLobby vLobby = new VLobby(lobby);
    VSubmenuConstructed() {
        lobby.restoreSetup();
        lobby.setListener(vLobby);

        // A launch with --deck3..--deck8 (e.g. MaMo's playtest against a whole Legacy Game table) opens with
        // that many seats; each new AI seat picks up the deck the CLI wrote to its per-seat deck pref.
        final int cliPlayerCount = Integer.getInteger(forge.view.Main.CLI_PLAYER_COUNT_PROPERTY, 0);
        while (lobby.getNumberOfSlots() < Math.min(cliPlayerCount, lobby.getSlotLimit())) {
            lobby.addSlot();
        }
        // --name1..--name8: each seat is named after the player whose deck sits there (MaMo's Legacy Game table).
        for (int seat = 0; seat < lobby.getNumberOfSlots(); seat++) {
            final String name = System.getProperty(forge.view.Main.CLI_SEAT_NAME_PROPERTY_PREFIX + seat);
            if (name != null && !name.isEmpty()) {
                lobby.getSlot(seat).setName(name);
            }
        }

        vLobby.setPlayerChangeListener(lobby::applyToSlot);

        vLobby.update(false);
    }

    public VLobby getLobby() {
        return vLobby;
    }

    /** The lobby model behind {@link #getLobby()}: seats, their names and decks. */
    public GameLobby getGameLobby() {
        return lobby;
    }

    /////////////////////////////////////
    //========== Overridden from IVDoc

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getDocumentID()
     */
    @Override
    public EDocID getDocumentID() {
        return EDocID.HOME_CONSTRUCTED;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getTabLabel()
     */
    @Override
    public DragTab getTabLabel() {
        return tab;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getLayoutControl()
     */
    @Override
    public CSubmenuConstructed getLayoutControl() {
        return CSubmenuConstructed.SINGLETON_INSTANCE;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#setParentCell(forge.gui.framework.DragCell)
     */
    @Override
    public void setParentCell(DragCell cell0) {
        this.parentCell = cell0;
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.IVDoc#getParentCell()
     */
    @Override
    public DragCell getParentCell() {
        return parentCell;
    }

    /* (non-Javadoc)
     * @see forge.gui.home.IVSubmenu#getGroupEnum()
     */
    @Override
    public EMenuGroup getGroupEnum() {
        return EMenuGroup.SANCTIONED;
    }

    /* (non-Javadoc)
     * @see forge.gui.home.IVSubmenu#getMenuTitle()
     */
    @Override
    public String getMenuTitle() {

        return localizer.getMessage("lblConstructed");
    }

    /* (non-Javadoc)
     * @see forge.gui.home.IVSubmenu#getItemEnum()
     */
    @Override
    public EDocID getItemEnum() {
        return EDocID.HOME_CONSTRUCTED;
    }

    /* (non-Javadoc)
     * @see forge.gui.home.IVSubmenu#populate()
     */
    @Override
    public void populate() {
        final JPanel container = VHomeUI.SINGLETON_INSTANCE.getPnlDisplay();

        container.removeAll();
        container.setLayout(new MigLayout("insets 0, gap 0, wrap 1, ax right"));
        container.add(vLobby.getLblTitle(), "w 80%, h 40px!, gap 0 0 15px 15px, span 2, al right, pushx");

        for (final FDeckChooser fdc : vLobby.getDeckChoosers()) {
            fdc.populate();
            fdc.restoreSavedState(); // Restore saved deck selections every time
        }

        container.add(vLobby.getConstructedFrame(), "gap 20px 20px 20px 0px, push, grow");
        container.add(vLobby.getPanelStart(), "gap 0 0 3.5%! 3.5%!, ax center");

        if (container.isShowing()) {
            container.validate();
            container.repaint();
        }

        if (!vLobby.getPlayerPanels().isEmpty()) {
            vLobby.changePlayerFocus(0);
        }
    }
}
