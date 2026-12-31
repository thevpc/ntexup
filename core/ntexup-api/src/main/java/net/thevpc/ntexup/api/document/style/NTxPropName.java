package net.thevpc.ntexup.api.document.style;

/**
 *
 * @author vpc
 */
public class NTxPropName {

    public static final String WIDTH="width";
    public static final String HEIGHT="height";

    /**
     * Defines the target coordinate within the parent's region where the component is placed.
     * <p>In NTexUp's purely relative system, a value of 50 represents 50% of the
     * allowed region's dimension. If specified with a 'P' suffix (e.g., 50%P),
     * it resolves against the full Page dimensions instead of the immediate parent.</p>
     * <b>Role:</b> The "World" side of the external placement pin.
     */
    public static final String POSITION="position";

    /**
     * Defines the dimensions of the component's bounding box relative to its parent.
     * <p>Like all NTexUp metrics, this is percentage-based. A size of (100, 100)
     * instructs the component to occupy the full width and height of its
     * allowed region.</p>
     * <b>Role:</b> Determines the "Frame" for both layout and internal content.
     */
    public static final String SIZE="size";
    /**
     * The 'Pin' point inside the component's own area.
     * * Value is a percentage of the component's calculated size.
     * * 50 is equivalent to 50% (0.5).
     */
    public static final String ORIGIN="origin";

    /**
     * The 'Pin' point inside the internal drawing (e.g., Circle/Image).
     * * Value is a percentage of the intrinsic content size.
     * * Ensures the 'Ink' remains aligned correctly when it
     * doesn't fill the entire component box (e.g., aspect ratio constraints).
     */
    public static final String CONTENT_ORIGIN = "content-origin";

    /**
     * A high-level shortcut property that synchronizes {@link #POSITION} and {@code ORIGIN}.
     * <p>Setting {@code at: center} (or 50) automatically sets the parent's
     * target position to 50% and the component's own origin (handle) to 50%.
     * This ensures the component is perfectly centered on that point without
     * manual coordinate mapping.</p>
     * <b>Role:</b> Unified "External" placement.
     */
    public static final String AT="at";

    /**
     * A high-level shortcut property that synchronizes {@link #CONTENT_POSITION}
     * and {@code CONTENT_ORIGIN}.
     * <p>Used primarily for components with intrinsic aspect ratios (like Circles or Images).
     * It defines where the "Ink" sits inside the component's {@link #SIZE} box.
     * For example, {@code align: left} ensures the content touches the left edge
     * of its box even if it doesn't fill the width.</p>
     * <b>Role:</b> Unified "Internal" content alignment.
     */
    public static final String ALIGN="align";

    /**
     * Defines the target coordinate within the component's own bounds for internal drawing.
     * <p>This allows for precise placement of the content "Ink" inside the
     * component's frame. It operates on the same relative scale (0-100) as
     * the external {@link #POSITION}.</p>
     * <b>Role:</b> The "World" side of the internal content pin.
     */
    public static final String CONTENT_POSITION="content-position";

    public static final String TEXT_WRAP="text-wrap";
    /** {@code none} (default) or {@code shrink}: reduce the font until the text fits its sized box. */
    public static final String TEXT_FIT="text-fit";
    /** floor of {@code text-fit: shrink}, same units as {@code font-size}; default 60 percent of the font size. */
    public static final String MIN_FONT_SIZE="min-font-size";
    public static final String WRAP="wrap";
    public static final String TEXT_ALIGN="text-align";
    public static final String TEXT_HALIGN="text-halign";
    /**
     * Vertical alignment of a bullet marker in its row: {@code center} (default) or {@code top}.
     * Useful when items are taller than one line, eg {@code bullet-align: top}.
     */
    public static final String BULLET_ALIGN="bullet-align";

    /**
     * Shape of the marker of an {@code ul} list. One of {@code circle} (default), {@code square},
     * {@code rectangle}, {@code round-rectangle}, {@code triangle}, {@code diamond},
     * {@code hexagon}, {@code pentagon}, {@code octagon}, {@code image} or {@code none}.
     * <p>Any other registered node type name is accepted as well, eg {@code star}.</p>
     * <p>Can be defined per nesting level with a {@code -<level>} suffix,
     * eg {@code bullet-shape-2: square}.</p>
     */
    public static final String BULLET_SHAPE="bullet-shape";
    /**
     * Image used by bullets of shape {@code image}. Accepts the same values as the
     * {@code image} node ({@code value} property). Can be defined per nesting level with a
     * {@code -<level>} suffix, eg {@code bullet-image-3: "icon.png"}.
     */
    public static final String BULLET_IMAGE="bullet-image";
    /**
     * Size of a bullet marker. A plain number, {@code em} and {@code %} are a ratio of the font
     * size of the item ({@code 0.4} means 40% of the text height), while an absolute unit
     * ({@code %P}, {@code px}, {@code pt}, {@code in}, {@code mm} ...) is used as is.
     * <p>Can be defined per nesting level with a {@code -<level>} suffix,
     * eg {@code bullet-size-2: 0.3}.</p>
     */
    public static final String BULLET_SIZE="bullet-size";
    /**
     * Color of a bullet marker, any color expression. Defaults to the text color of the list, so
     * that markers look like part of the text rather than a foreign accent.
     * <p>Can be defined per nesting level with a {@code -<level>} suffix,
     * eg {@code bullet-color-2: red}.</p>
     */
    public static final String BULLET_COLOR="bullet-color";
    /**
     * Corner radius ratio of a {@code round-rectangle} bullet, between {@code 0} (sharp corners)
     * and {@code 0.5} (fully rounded ends). Defaults to {@code 0.42}.
     * <p>Can be defined per nesting level with a {@code -<level>} suffix,
     * eg {@code bullet-round-2: 0.1}.</p>
     */
    public static final String BULLET_ROUND="bullet-round";
    /**
     * Marker styles of an {@code ol} list, one per nesting level. Each style is a string of
     * modes, eg {@code "V1a1"} (default: upper roman, arabic, lower alphabetic) or a list of
     * styles eg {@code numbering: ["1", "a", "i"]}. A mode is one of {@code 1} (arabic),
     * {@code a} (lower alphabetic), {@code A} (upper alphabetic), {@code i} (lower roman),
     * {@code I} or {@code V} (upper roman). Can be defined per nesting level with a
     * {@code -<level>} suffix, eg {@code numbering-2: "1"}.
     */
    public static final String NUMBERING="numbering";
    /**
     * When {@code true}, nested markers of an {@code ol} list include the index of their parent
     * item, eg {@code 1.1} instead of {@code 1}. Defaults to {@code false}.
     */
    public static final String NUMBERING_PARENT="numbering-parent";
    /**
     * When {@code true}, the items of a list are spread over the available height instead of
     * being packed at the top.
     */
    public static final String DISTRIBUTE="distribute";

    public static final String FONT_FAMILY="font-family";
    /** families tried, in order, for characters the font-family cannot display (default: Noto Sans Arabic, DejaVu Sans, SansSerif) */
    public static final String FONT_FALLBACK="font-fallback";
    /** base direction of text: ltr (default), rtl or auto (from the first strongly directional character); inherited */
    public static final String DIR="dir";
    /** digit shapes: latin (default), arabic-indic, or auto (follows the text direction); inherited */
    public static final String DIGITS="digits";
    /** language of the generated and looked-up text (BCP 47: ar, ar-MA, fr); inherited */
    public static final String LOCALE="locale";
    /** {@code mirror:false} keeps a container's layout left-to-right under {@code dir:rtl} (diagrams, plots); inherited */
    public static final String MIRROR="mirror";
    /**
     * {@code mirror-position:true} makes a node and its descendants place their boxes from the right under
     * {@code dir:rtl}: the box computed from {@code position}, {@code origin} and {@code size} is reflected across
     * the parent's box. Themes set it on their pages so that headers, footers and art flip as a whole;
     * {@code mirror:false} keeps a subtree as written. Inherited; false by default.
     */
    public static final String MIRROR_POSITION="mirror-position";
    /**
     * {@code flip-x:true} draws a node and its children mirrored left to right about the middle of the node's own
     * box. Decorative art made of polygons, curves or a picture cannot be placed from the right by
     * {@code mirror-position} (its shapes carry absolute points), so themes flip the art group instead.
     * Do not put text in it: the letters would be mirrored. Not inherited.
     */
    public static final String FLIP_X="flip-x";
    /** extra space between letters, as a fraction of the font size (e.g. 0.12) */
    public static final String LETTER_SPACING="letter-spacing";
    public static final String FONT_SIZE="font-size";
    public static final String STROKE="stroke";
    public static final String FONT_BOLD="font-bold";
    public static final String FONT_ITALIC="font-italic";
    public static final String FONT_UNDERLINED="font-underlined";
    public static final String FONT_STRIKE="font-strike";
    public static final String LINE_COLOR="line-color";
    public static final String MESH_COLOR="mesh-color";
    public static final String CONTOUR_COLOR="contour-color";
    public static final String FOREGROUND_COLOR="foreground-color";
    public static final String COLOR="color";
    public static final String BACKGROUND_COLOR="background-color";
    public static final String COLORS ="colors";
    public static final String GRID_COLOR="grid-color";
    public static final String DRAW_GRID="draw-grid";
    public static final String FILL_BACKGROUND="fill-background";
    public static final String DRAW_CONTOUR="draw-contour";
    public static final String COMPONENT_NAME="component-name";
    public static final String PRESERVE_ASPECT_RATIO ="preserve-aspect-ratio";
    public static final String ROUND_CORNER="round-corner";
    public static final String COLSPAN="colspan";
    public static final String ROWSPAN="rowspan";
    public static final String COL_SPAN="col-span";
    public static final String ROW_SPAN="row-span";
    public static final String COLWEIGHT="colweight";
    public static final String ROWWEIGHT="rowweight";
    public static final String COL_WEIGHT="col-weight";
    public static final String ROW_WEIGHT="row-weight";
    public static final String GRID_WEIGHT="grid-weight";
    public static final String THREED ="threed";
    public static final String RAISED="raised";
    public static final String COLUMNS="columns";
    public static final String POINTS="points";
    public static final String POINT="point";
    public static final String COUNT="count";
    public static final String ROWS="rows";
    public static final String ROWS_WEIGHT="rows-weight";
    public static final String GRID_FIT="grid-fit";
    public static final String CELL_FIT="cell-fit";
    /**
     * Alignment of each line of a wrapping {@code flow}: {@code start} (default), {@code center} or {@code end}.
     */
    public static final String FLOW_ALIGN="flow-align";
    /** Space between the tracks of a grid, row or column, on both axes. */
    public static final String GAP="gap";
    /** Space between columns; overrides {@link #GAP} on the horizontal axis. */
    public static final String COL_GAP="col-gap";
    /** Space between rows; overrides {@link #GAP} on the vertical axis. */
    public static final String ROW_GAP="row-gap";
    public static final String COL_FIT="col-fit";
    public static final String ROW_FIT="row-fit";
    public static final String COLUMNS_WEIGHT="columns-weight";
    public static final String CLASS ="class";
    public static final String SECTION="section";
    public static final String SECTION_ROW="section-row";
    public static final String BODY_ROW="body-row";
    public static final String ROW_INDEX="row-index";
    public static final String COL_INDEX="col-index";
    /** Number of rows in the section (header, body or footer) a table row or cell belongs to. */
    public static final String SECTION_ROWS="section-rows";
    /** Number of columns of the table a cell belongs to. */
    public static final String COL_COUNT="col-count";
    public static final String HIDE ="disabled";
    public static final String NAME="name";
    public static final String MAX_X="xmax";
    public static final String MAX_Y="ymax";
    public static final String VALUE="value";
    public static final String DISPLAY_NAME="display-name";
    public static final String MODE="mode";
    public static final String FILE="file";
    public static final String LANG="lang";
    public static final String FROM="from";
    public static final String START_ARROW ="start-arrow";
    public static final String END_ARROW ="end-arrow";
    public static final String TO="to";
    public static final String CTRL="ctrl";
    public static final String CTRL1="ctrl1";
    public static final String CTRL2="ctrl2";
    public static final String PADDING="padding";
    public static final String MARGIN="margin";
    public static final String ROTATE="rotate";
    public static final String SHADOW="shadow";

    /**
     * What happens to the parts of a node's painting that leave its own layout
     * box: {@code visible} (default, no crop), {@code hidden}/{@code clip}
     * (hard crop at the box, optionally inflated by {@link #OVERFLOW_MARGIN})
     * or {@code fade} (crop with a soft alpha feather described by
     * {@link #OVERFLOW_FADE}). Purely visual: it never affects layout.
     *
     * @see NTxOverflow
     */
    public static final String OVERFLOW="overflow";
    /**
     * Extra (positive) or reduced (negative) margin applied to the overflow crop
     * box, relative to the node's own bounds. Accepts 1, 2 or 4 sizes like the
     * CSS margin shorthand.
     */
    public static final String OVERFLOW_MARGIN="overflow-margin";
    /**
     * Width of the soft alpha feather used when {@link #OVERFLOW} is
     * {@code fade}. The feather sits at the outer edge of the crop box (so with
     * a large enough {@link #OVERFLOW_MARGIN} it lies outside the node bounds).
     * Accepts 1, 2 or 4 sizes like the CSS margin shorthand.
     */
    public static final String OVERFLOW_FADE="overflow-fade";

    /**
     * Declares that a component, and everything inside it, may overlap other components: the layout check does not
     * report an overlap in which any member of that subtree takes part. The nearest declaration wins, so a nested
     * {@code allow-overlap: false} turns the check back on for its own subtree.
     */
    public static final String ALLOW_OVERLAP="allow-overlap";

    public static final String DEBUG = "debug";
    public static final String DEBUG_COLOR="debug-color";
    public static final String ELLIPSE_H = "ellipse-height" ;
    public static final String SEGMENT_COUNT = "segment-count" ;
    public static final String TOP_COLOR = "top-color" ;
    public static final String INNER_RADIUS = "inner-radius" ;
    public static final String START_ANGLE = "start-angle" ;
    public static final String EXTENT_ANGLE = "extent-angle" ;
    public static final String END_ANGLE = "end-angle" ;
    public static final String SLICE_COUNT = "slice-count" ;
    public static final String SLICES = "slices" ;
    public static final String DASH = "dash" ;

    public static final String TRANSPARENT_COLOR = "transparent-color";
    public static final String ARGS = "args";
    public static final String LAYOUT = "layout";
    /** Positive group number advanced by the presentation's Next action. */
    public static final String REVEAL_STEP = "reveal-step";
    /** Name of the architecture zone a graph vertex belongs to. */
    public static final String ZONE = "zone";
    /** Seconds after page entry or the activation of a reveal group. */
    public static final String REVEAL_AFTER = "reveal-after";
    /** Seconds over which the component is uncovered from left to right. */
    public static final String WIPE_DURATION = "wipe-duration";
    /** Easing of the enter wipe: linear (default), ease-in, ease-out, ease-in-out or step. */
    /** {@code full} (default), {@code reduced} or {@code instant}: how much reveal motion this deck plays at most. */
    public static final String MOTION = "motion";
    /** On a page: how the view arrives at it: none (default), fade, slide-left, slide-right, slide-up, slide-down. */
    public static final String TRANSITION = "transition";
    /** Seconds the page's transition takes; default 0.4. */
    public static final String TRANSITION_DURATION = "transition-duration";
    /** Easing of the page's transition; default ease-in-out. */
    public static final String TRANSITION_EASING = "transition-easing";
    public static final String REVEAL_EASING = "reveal-easing";
    /** Enter effect: wipe (default), fade, slide-up, slide-down, slide-left, slide-right. Slides also fade in. */
    public static final String REVEAL_EFFECT = "reveal-effect";
    /** Distance of a slide, as a percentage of the component's own width (left, right) or height (up, down); default 25. */
    public static final String REVEAL_DISTANCE = "reveal-distance";
    /** On a container: {@code together} (default), {@code delay} or {@code step}; reveals its children in order. */
    public static final String REVEAL_CHILDREN = "reveal-children";
    /** Seconds between children of a {@code reveal-children: delay} container; default 0.3. */
    public static final String REVEAL_STAGGER = "reveal-stagger";
    /** Number of leading children a {@code reveal-children} sequence leaves out (shown at once). */
    public static final String REVEAL_SKIP = "reveal-skip";

    public static final String PENDING = "pending";
    public static final String PENDING_TEXT = "pending-text";
    public static final String PENDING_COLOR = "pending-color";
    public static final String PENDING_BACKGROUND = "pending-background";
}
