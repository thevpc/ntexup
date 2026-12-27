package net.thevpc.ntexup.cmdline.options;

import net.thevpc.ntexup.api.renderer.NTxPageOrientation;
import net.thevpc.ntexup.api.renderer.NTxPdfMode;
import net.thevpc.nuts.io.NPath;

import java.util.ArrayList;
import java.util.List;

/**
 * One render target of the command line (pdf, image, html-folder, ...). The parser
 * keeps a running instance whose values stay until redefined and snapshots it with
 * {@link #copy()} for every target ; a null value means "built-in default".
 */
public class GenerateActionOptions extends ActionOptions {
    public OutputFormat outputFormat = OutputFormat.PDF;
    /** a directory when {@link #outputDirectory}, a file otherwise ; null = current folder */
    public NPath output;
    public boolean outputDirectory;
    /** null = every page */
    public List<Integer> pages;
    public Integer dpi;
    /** --dpi was given for this very target (not inherited) : only then does it turn a pdf raster */
    public boolean dpiOwn;
    public String imageFormat;
    public Integer gridX;
    public Integer gridY;
    public Float marginTop;
    public Float marginBottom;
    public Float marginLeft;
    public Float marginRight;
    public Integer pageWidth;
    public Integer pageHeight;
    public NTxPageOrientation orientation;
    public boolean showPageNumber;
    public NTxPdfMode pdfMode;
    public Integer htmlWidth;
    public boolean htmlNoAnimate;
    public boolean htmlStandalone;
    public boolean htmlNoMinify;
    /** image: caption every page with its number and source file */
    public boolean pageLabels;
    public boolean exportSteps;
    public String inkFile;
    /** dump: capture level ({@code ntxgraphics} or {@code graphics2d}) */
    public String dumpLevel;
    /** dump: also embed the sha256 of the equivalent png rendering of each page */
    public boolean dumpWithImage;
    /** dump: do not ask extensions for extra semantic infos, capture paint primitives only */
    public boolean dumpNoInfos;
    public boolean dumpStyles;
    public boolean checkLayout;

    public GenerateActionOptions() {
        super(Action.GENERATE);
    }

    public GenerateActionOptions copy() {
        GenerateActionOptions c = new GenerateActionOptions();
        c.outputFormat = outputFormat;
        c.output = output;
        c.outputDirectory = outputDirectory;
        c.pages = pages == null ? null : new ArrayList<>(pages);
        c.dpi = dpi;
        c.dpiOwn = dpiOwn;
        c.imageFormat = imageFormat;
        c.gridX = gridX;
        c.gridY = gridY;
        c.marginTop = marginTop;
        c.marginBottom = marginBottom;
        c.marginLeft = marginLeft;
        c.marginRight = marginRight;
        c.pageWidth = pageWidth;
        c.pageHeight = pageHeight;
        c.orientation = orientation;
        c.showPageNumber = showPageNumber;
        c.pdfMode = pdfMode;
        c.htmlWidth = htmlWidth;
        c.htmlNoAnimate = htmlNoAnimate;
        c.htmlStandalone = htmlStandalone;
        c.htmlNoMinify = htmlNoMinify;
        c.pageLabels = pageLabels;
        c.exportSteps = exportSteps;
        c.inkFile = inkFile;
        c.dumpLevel = dumpLevel;
        c.dumpWithImage = dumpWithImage;
        c.dumpNoInfos = dumpNoInfos;
        c.dumpStyles = dumpStyles;
        c.checkLayout = checkLayout;
        return c;
    }
}
