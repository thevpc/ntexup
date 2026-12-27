/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package net.thevpc.ntexup.engine.renderer.pdf;


import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Supplier;

import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.engine.NTxCompiledPage;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.ink.NTxInkPainter;
import net.thevpc.ntexup.api.ink.NTxInkSession;
import net.thevpc.ntexup.api.renderer.*;
import net.thevpc.nuts.util.NIllegalArgumentException;
import net.thevpc.nuts.io.NIOException;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;
import org.openpdf.text.*;
import org.openpdf.text.pdf.*;
import org.xhtmlrenderer.pdf.ITextRenderer;

/**
 * @author vpc
 */
public class PdfDocumentRenderer extends NTxDocumentStreamRendererBase implements NTxDocumentStreamRenderer {

    private NTxDocumentRendererContext rendererContext = new NTxDocumentRendererContextImpl();


    public PdfDocumentRenderer(NTxEngine engine, NTxDocumentStreamRendererConfig config) {
        super(engine);
        this.config = config;

    }

    @Override
    public NTxDocumentView renderSupplier(NTxDocumentRendererSupplier documentSupplier) {
        NTxCompiledDocument document = documentSupplier.get(rendererContext);
        Object outputTarget = output;
        if (outputTarget == null) {
            outputTarget = NPath.of("document.pdf");
        }
        if (outputTarget instanceof NPath) {
            try (OutputStream os = ((NPath) outputTarget).mkParentDirs().outputStream()) {
                renderStream(document, os);
            } catch (IOException ex) {
                throw new NIOException(ex);
            }
        } else if (outputTarget instanceof OutputStream) {
            renderStream(document, (OutputStream) outputTarget);
        }
        return null;
    }


    public void renderStream(NTxCompiledDocument document, OutputStream stream) {
        NTxDocumentStreamRendererConfig config = engine.tools().validateDocumentStreamRendererConfig(this.config);
        if (config.getPdfMode() == NTxPdfMode.RASTER) {
            renderStreamRaster(document, stream);
        } else {
            PdfVectorRenderer.renderStream(engine, document, config, stream);
        }
    }


    public void renderStreamRaster(NTxCompiledDocument document, OutputStream stream) {
        NTxDocumentStreamRendererConfig config = engine.tools().validateDocumentStreamRendererConfig(this.config);
        Document pdfDocument = new Document();
        try {
            PdfWriter pdfWriter = PdfWriter.getInstance(pdfDocument, stream);
            applyConfigSettings(pdfDocument, pdfWriter);
            pdfDocument.open();
            addContent(pdfDocument);

            int imagesPerRow = config.getGridX();
            int imagesPerColumn = config.getGridY();
            int imagesPerPage = imagesPerRow * imagesPerColumn;
            List<NTxCompiledPage> pages = document.pages();
            int imageCount = 0;
            float margin = 10f;
            float marginLeft = config.getMarginLeft() >= 0 ? config.getMarginLeft() : 0;
            float marginRight = config.getMarginRight() >= 0 ? config.getMarginRight() : 0;
            float marginTop = config.getMarginTop() >= 0 ? config.getMarginTop() : 0;
            float marginBottom = config.getMarginBottom() >= 0 ? config.getMarginBottom() : 0;

            Rectangle pdfPageSize = resolvePageSize(config);
            float usableWidth = pdfPageSize.getWidth() - marginLeft - marginRight;
            float usableHeight = pdfPageSize.getHeight() - marginTop - marginBottom;

            float totalMarginWidth = (imagesPerRow - 1) * margin;
            float totalMarginHeight = (imagesPerColumn - 1) * margin;

            float cellWidth = (usableWidth - totalMarginWidth) / imagesPerRow;
            float cellHeight = (usableHeight - totalMarginHeight) / imagesPerColumn;

            int dpi = config.getDpi() > 0 ? config.getDpi() : 200;
            float pointsPerInch = 72f;
            int pixelWidth = (int)(cellWidth * dpi / pointsPerInch);
            int pixelHeight = (int)(cellHeight * dpi / pointsPerInch);

            PdfPTable table = null;

            if (document.hasPendingFutures()) {
                document.awaitFutures();
            }

            NTxInkSession ink = config.getInkFile() == null || config.getInkFile().isBlank() ? null
                    : NTxInkSession.read(java.nio.file.Path.of(config.getInkFile()));
            List<NTxStepPages.Entry> entries = new ArrayList<>();
            for (NTxCompiledPage p : pages) {
                entries.addAll(NTxStepPages.expand(engine, p, config.isExportSteps()));
            }
            for (NTxStepPages.Entry entry : entries) {
                NTxCompiledPage page0 = entry.page();
                if (imageCount % imagesPerPage == 0) {
                    if (table != null) {
                        pdfDocument.add(table);
                        pdfDocument.newPage();
                    }
                    table = new PdfPTable(imagesPerRow);
                    table.setWidthPercentage(100);
                    table.setTotalWidth(usableWidth);
                    table.setLockedWidth(true);
                }
                byte[] pageBytes = engine.renderImageBytes(
                        page0,
                        NTxStepPages.configure(new NTxNodeRendererConfig((int) pixelWidth, (int) pixelHeight)
                                .withAnimate(false)
                                .withPrint(true), entry)
                );
                if (ink != null) {
                    pageBytes = NTxInkPainter.paintOnPng(pageBytes, ink.page(page0.index() + 1).strokes());
                }
                Image img = Image.getInstance(pageBytes);
                img.scaleToFit(cellWidth, cellHeight);

                PdfPCell cell = new PdfPCell(img, true);
                cell.setPadding(0);
                cell.setFixedHeight(cellHeight);
                cell.setHorizontalAlignment(Element.ALIGN_CENTER);
                cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
                cell.setBorder(Rectangle.NO_BORDER);

                // Adding margins between cells
                if (imageCount % imagesPerRow != 0) {
                    cell.setPaddingLeft(margin / 2);
                }
                if ((imageCount + 1) % imagesPerRow != 0) {
                    cell.setPaddingRight(margin / 2);
                }
                if (imageCount >= imagesPerRow) {
                    cell.setPaddingTop(margin / 2);
                }
                if (imageCount < imagesPerPage - imagesPerRow) {
                    cell.setPaddingBottom(margin / 2);
                }

                table.addCell(cell);
                imageCount++;
            }

            if (document.hasPendingFutures()) {
                document.awaitFutures();
            }

            if (table != null) {
                while (imageCount % imagesPerPage != 0) {
                    PdfPCell emptyCell = new PdfPCell();
                    emptyCell.setBorder(Rectangle.NO_BORDER);
                    emptyCell.setFixedHeight(cellHeight);
                    table.addCell(emptyCell);

                    imageCount++;
                }
                pdfDocument.add(table);
            }

            if (config.isShowDate() || config.isShowFileName()) {
                pdfDocument.newPage();
                PdfPTable footerTable = new PdfPTable(1);
                footerTable.setWidthPercentage(100);
                footerTable.setSpacingBefore(10);

                if (config.isShowFileName()) {
                    String fileName = "MyDocument.pdf";
                    PdfPCell fileNameCell = new PdfPCell(new Phrase("File: " + fileName));
                    fileNameCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
                    fileNameCell.setBorder(Rectangle.NO_BORDER);
                    footerTable.addCell(fileNameCell);
                }

                if (config.isShowDate()) {
                    java.util.Date date = new java.util.Date();
                    PdfPCell dateCell = new PdfPCell(new Phrase("Date: " + date.toString()));
                    dateCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
                    dateCell.setBorder(Rectangle.NO_BORDER);
                    footerTable.addCell(dateCell);
                }

                pdfDocument.add(footerTable);
            }

        } catch (Exception ex) {
            throw new NIOException(ex);
        } finally {
            if (pdfDocument.isOpen()) {
                try {
                    pdfDocument.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private Rectangle resolvePageSize(NTxDocumentStreamRendererConfig config) {
        Rectangle base;
        if (config.getPageWidth() > 0 && config.getPageHeight() > 0) {
            base = new Rectangle(config.getPageWidth(), config.getPageHeight());
        } else {
            base = PageSize.A4;
        }
        if (config.getOrientation() == NTxPageOrientation.LANDSCAPE) {
            return base.getWidth() >= base.getHeight() ? base : base.rotate();
        } else {
            return base.getHeight() >= base.getWidth() ? base : base.rotate();
        }
    }

    private void applyConfigSettings(Document document, PdfWriter pdfWriter) throws DocumentException {
        NTxDocumentStreamRendererConfig config = engine.tools().validateDocumentStreamRendererConfig(this.config);
        document.setPageSize(resolvePageSize(config));
        document.setMargins(config.getMarginLeft(), config.getMarginRight(), config.getMarginTop(), config.getMarginBottom());
        if (config.isShowPageNumber()) {
            PageNumberEvent pageNumberEvent = new PageNumberEvent();
            pdfWriter.setPageEvent(pageNumberEvent);
        }
    }


    private void addContent(Document document) throws DocumentException {
        NTxDocumentStreamRendererConfig config = engine.tools().validateDocumentStreamRendererConfig(this.config);
        if (config.isShowFileName()) {
            String fileName = "my-document.pdf";
            PdfPTable table = new PdfPTable(1);
            table.setWidthPercentage(100);
            table.setSpacingBefore(10);
            PdfPCell cell = new PdfPCell(new Phrase("File: " + fileName));
            cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
            cell.setBorder(Rectangle.NO_BORDER);
            table.addCell(cell);
            document.add(table);
        }

        if (config.isShowDate()) {
            java.util.Date date = new java.util.Date();
            PdfPTable table = new PdfPTable(1);
            table.setWidthPercentage(100);
            table.setSpacingBefore(10);
            PdfPCell cell = new PdfPCell(new Phrase("Date: " + date.toString()));
            cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
            cell.setBorder(Rectangle.NO_BORDER);
            table.addCell(cell);
            document.add(table);
        }
    }

    private class PageNumberEvent extends PdfPageEventHelper {
        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            Phrase header = new Phrase("Page " + writer.getPageNumber());
            ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT, header, document.right() - 50, document.top() + 10, 0);
        }
    }


//}
//
//
//    private byte[] createPageImage(int sizeWidth, int sizeHeight, NTxNode page, NTxMessageList messages2) {
//        BufferedImage newImage = new BufferedImage(
//                sizeWidth, sizeHeight, BufferedImage.TYPE_INT_ARGB);
//
//        Graphics2D g = newImage.createGraphics();
//        NTxGraphics gh = engine.createGraphics(g);
//        NTxNodeRenderer renderer = engine.renderManager().getRenderer(page.type()).get();
//        renderer.render(page, new PdfNTxNodeRendererContext(engine, gh, new Dimension(sizeWidth, sizeHeight), session, messages2));
//        ByteArrayOutputStream bos = new ByteArrayOutputStream();
//        try {
//            ImageIO.write(newImage, "png", bos);
//        } catch (IOException e) {
//            throw new RuntimeException(e);
//        }
//        return bos.toByteArray();
//    }


//    public void renderStream(NTxDocument document, OutputStream stream) {
//        try {
//            NTxMessageList messages2 = this.messages;
//            if (messages2 == null) {
//                messages2 = new NTxMessageListImpl(session, engine.computeSource(document.root()));
//            }
//            document = engine.compileDocument(document, messages2).get();
//            NTxDocumentStreamRenderer htmlRenderer = engine.newStreamRenderer("html");
//            List<Supplier<InputStream>> all = new ArrayList<>();
//            for (NTxNode page : document.pages()) {
//                Supplier<InputStream> y = renderPage(page, htmlRenderer);
//                if (y != null) {
//                    all.add(y);
//                }
//            }
//            mergePdfFiles(all, stream);
//        } catch (IOException | DocumentException ex) {
//            throw new NIOException(session, ex);
//        }
//    }

    @Override
    public NTxDocumentStreamRenderer renderNode(NTxNode part, OutputStream out) {
        try {
            NTxDocumentStreamRenderer htmlRenderer = engine.newHtmlRenderer().get();
            List<Supplier<InputStream>> all = new ArrayList<>();
            for (NTxNode page : engine.tools().resolvePages(part)) {
                Supplier<InputStream> y = renderPage(page, htmlRenderer);
                if (y != null) {
                    all.add(y);
                }
            }
            mergePdfFiles(all, out);
        } catch (IOException | DocumentException ex) {
            throw new NIOException(ex);
        }
        return this;
    }

    public Supplier<InputStream> renderPage(NTxNode part, NTxDocumentStreamRenderer htmlRenderer) {
        try {
            ByteArrayOutputStream bos2 = new ByteArrayOutputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            PrintStream ps = new PrintStream(bos);
            htmlRenderer.renderNode(part, ps);
            ps.flush();
            ITextRenderer renderer = new ITextRenderer();
            renderer.setDocumentFromString(bos.toString(), "./base.html");
            renderer.layout();
            renderer.createPDF(bos2);
            //perhaps I need to store to disk
            return () -> new ByteArrayInputStream(bos2.toByteArray());
        } catch (DocumentException e) {
            throw new NIllegalArgumentException(NMsg.ofC("invalid parse %s", "file"), e);
        }
    }

    // thanks to
    // https://stackoverflow.com/questions/3585329/how-to-merge-two-pdf-files-into-one-in-java
    private void mergePdfFiles(
            List<Supplier<InputStream>> inputPdfList,
            OutputStream outputStream) throws IOException, DocumentException {
        //Create document and pdfReader objects.
        Document document = new Document();
        List<PdfReader> readers
                = new ArrayList<PdfReader>();
        int totalPages = 0;

        //Create pdf Iterator object using inputPdfList.
        Iterator<Supplier<InputStream>> pdfIterator
                = inputPdfList.iterator();

        // Create reader list for the input pdf files.
        while (pdfIterator.hasNext()) {
            try (InputStream pdf = pdfIterator.next().get()) {
                PdfReader pdfReader = new PdfReader(pdf);
                readers.add(pdfReader);
                totalPages = totalPages + pdfReader.getNumberOfPages();
            }
        }

        // Create writer for the outputStream
        PdfWriter writer = PdfWriter.getInstance(document, outputStream);

        //Open document.
        document.open();

        //Contain the pdf data.
        PdfContentByte pageContentByte = writer.getDirectContent();

        PdfImportedPage pdfImportedPage;
        int currentPdfReaderPage = 1;
        Iterator<PdfReader> iteratorPDFReader = readers.iterator();

        // Iterate and process the reader list.
        while (iteratorPDFReader.hasNext()) {
            PdfReader pdfReader = iteratorPDFReader.next();
            //Create page and add content.
            while (currentPdfReaderPage <= pdfReader.getNumberOfPages()) {
                document.newPage();
                pdfImportedPage = writer.getImportedPage(
                        pdfReader, currentPdfReaderPage);
                pageContentByte.addTemplate(pdfImportedPage, 0, 0);
                currentPdfReaderPage++;
            }
            currentPdfReaderPage = 1;
        }

        //Close document and outputStream.
        outputStream.flush();
        document.close();
    }

    public void renderPagePart(NTxNode part, PrintStream out) {
        switch (part.type()) {
            case NTxNodeType.PAGE_GROUP:
            case NTxNodeType.GROUP:
                break;
            case NTxNodeType.PAGE:
                break;
            default:
                throw new IllegalArgumentException("invalid type " + part);
        }
    }

    private class NTxDocumentRendererContextImpl implements NTxDocumentRendererContext {

        public NTxDocumentRendererContextImpl() {
        }

    }
}
