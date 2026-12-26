package nl.ritlog.app;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.text.SimpleDateFormat;
import java.time.*;
import javax.xml.parsers.*;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.*;

public final class XlsxWriter {
    static final String NS="http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    static Document parse(byte[] bytes)throws Exception{
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
    }
    static Element element(Document d,String name){return d.createElementNS(NS,name);}
    static List<Element> elements(Element root,String name){
        List<Element> out=new ArrayList<>();NodeList n=root.getElementsByTagNameNS(NS,name);
        for(int i=0;i<n.getLength();i++)out.add((Element)n.item(i));return out;
    }
    static Element first(Element root,String name){List<Element> l=elements(root,name);return l.isEmpty()?null:l.get(0);}
    static void clear(Element e){while(e.hasChildNodes())e.removeChild(e.getFirstChild());e.removeAttribute("t");}
    static Element cell(Element row,String col){
        String ref=col+row.getAttribute("r");for(Element e:elements(row,"c"))if(ref.equals(e.getAttribute("r")))return e;
        Element c=element(row.getOwnerDocument(),"c");c.setAttribute("r",ref);
        for(Element e:elements(row,"c"))if(e.getAttribute("r").compareTo(ref)>0){row.insertBefore(c,e);return c;}row.appendChild(c);return c;
    }
    static void text(Element c,String value){
        clear(c);if(value==null||value.isEmpty())return;Document d=c.getOwnerDocument();c.setAttribute("t","inlineStr");
        Element is=element(d,"is"),t=element(d,"t");t.setAttributeNS("http://www.w3.org/XML/1998/namespace","xml:space","preserve");
        t.setTextContent(value);is.appendChild(t);c.appendChild(is);
    }
    static void number(Element c,double n){
        clear(c);if(!Trip.finite(n))return;Element v=element(c.getOwnerDocument(),"v");v.setTextContent(Double.toString(n));c.appendChild(v);
    }
    static void formula(Element c,String expr,double value){
        number(c,value);Element f=element(c.getOwnerDocument(),"f");f.setTextContent(expr);c.insertBefore(f,c.getFirstChild());
    }
    static byte[] xml(Document d)throws Exception{
        ByteArrayOutputStream b=new ByteArrayOutputStream();Transformer t=TransformerFactory.newInstance().newTransformer();
        t.setOutputProperty(OutputKeys.ENCODING,"UTF-8");t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION,"no");
        t.transform(new DOMSource(d),new StreamResult(b));return b.toByteArray();
    }
    static String monthLabel(String month){try{return YearMonth.parse(month).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy",new Locale("nl","NL")));}catch(Exception e){return month;}}
    public static void write(InputStream template,OutputStream output,String month,List<Trip> all)throws Exception{
        write(template,output,month,all,"","");
    }
    public static void write(InputStream template,OutputStream output,String month,List<Trip> all,String vehicle,String plate)throws Exception{
        ArrayList<Trip> trips=new ArrayList<>();for(Trip t:all)if(t.month().equals(month))trips.add(t);trips.sort(Comparator.comparingLong(x->x.start));
        int endRow=Math.max(85,5+trips.size()),printEnd=Math.max(20,5+trips.size());
        try(ZipInputStream in=new ZipInputStream(template);ZipOutputStream out=new ZipOutputStream(output)){
            ZipEntry e;byte[] buf=new byte[8192];
            while((e=in.getNextEntry())!=null){ByteArrayOutputStream data=new ByteArrayOutputStream();int n;while((n=in.read(buf))!=-1)data.write(buf,0,n);byte[] bytes=data.toByteArray();
                if(e.getName().equals("xl/worksheets/sheet1.xml")){
                    Document d=parse(bytes);Element root=d.getDocumentElement(),sheet=first(root,"sheetData");List<Element> rows=elements(sheet,"row");
                    Element last=rows.get(rows.size()-1);
                    for(int i=86;i<=endRow;i++){
                        Element r=(Element)last.cloneNode(true);r.setAttribute("r",String.valueOf(i));
                        for(Element c:elements(r,"c"))c.setAttribute("r",c.getAttribute("r").replaceAll("[0-9]+$",String.valueOf(i)));
                        sheet.appendChild(r);rows.add(r);
                    }
                    // Template includes mixed C:D merges that would hide values entered under D.
                    // Keep the C spacer and D as the consistent odometer column.
                    Element merges=first(root,"mergeCells");if(merges!=null){
                        for(Element m:elements(merges,"mergeCell"))if(m.getAttribute("ref").matches("C[0-9]+:D[0-9]+"))merges.removeChild(m);
                        merges.setAttribute("count",String.valueOf(elements(merges,"mergeCell").size()));
                    }
                    // Original validations constrain dates to 2012/2014; allow current dates.
                    Element validations=first(root,"dataValidations");if(validations!=null)root.removeChild(validations);
                    Element dim=first(root,"dimension");if(dim!=null)dim.setAttribute("ref","A1:L"+endRow);
                    text(cell(rows.get(0),"A"),"RITTENSTAAT  BEDRIJFSAUTO");
                    text(cell(rows.get(1),"D"),vehicle);
                    text(cell(rows.get(2),"D"),plate);
                    text(cell(rows.get(3),"D"),monthLabel(month));
                    boolean review=false,quality=false;
                    for(Trip trip:trips){review|=trip.needsReview();quality|=trip.hasQualityIssues();}
                    text(cell(rows.get(0),"I"),review?"GPS / onvolledig – controleer gegevens":quality?"Gecontroleerd – GPS/onvolledig":"");
                    for(int i=0;i<trips.size();i++){
                        Trip t=trips.get(i);int rowNum=i+6;Element r=rows.get(i+5);
                        Element date=cell(r,"A");date.setAttribute("s","21");
                        LocalDate day=Instant.ofEpochMilli(t.start).atZone(ZoneId.systemDefault()).toLocalDate();
                        number(date,day.toEpochDay()+25569);number(cell(r,"B"),i+1);
                        Element dcell=cell(r,"D");dcell.setAttribute("s",cell(r,"E").getAttribute("s"));
                        number(dcell,Trip.whole(t.fromOdo));number(cell(r,"E"),Trip.whole(t.toOdo));
                        if(Trip.finite(t.fromOdo)&&Trip.finite(t.toOdo))formula(cell(r,"F"),"E"+rowNum+"-D"+rowNum,t.wholeKm());
                        else number(cell(r,"F"),t.wholeKm());
                        text(cell(r,"G"),t.fromStreet.isEmpty()?Trip.coord(t.startLat,t.startLon):t.fromStreet);
                        text(cell(r,"H"),t.fromCity);text(cell(r,"I"),t.toStreet.isEmpty()?Trip.coord(t.endLat,t.endLon):t.toStreet);
                        text(cell(r,"J"),t.toCity);text(cell(r,"K"),t.initials);number(cell(r,"L"),Trip.finite(t.privateKm)?Math.min(Trip.whole(t.privateKm),t.wholeKm()):Double.NaN);
                    }
                    bytes=xml(d);
                }else if(e.getName().equals("xl/workbook.xml")){
                    Document d=parse(bytes);Element root=d.getDocumentElement();
                    for(Element name:elements(root,"definedName")){
                        if("_xlnm.Print_Area".equals(name.getAttribute("name")))name.setTextContent("Rittenadministratie!$A$1:$L$"+printEnd);
                        if("priveomrij".equals(name.getAttribute("name"))&&name.getTextContent().contains("#REF!"))name.getParentNode().removeChild(name);
                    }
                    Element calc=first(root,"calcPr");if(calc!=null){calc.setAttribute("fullCalcOnLoad","1");calc.setAttribute("calcMode","auto");}
                    bytes=xml(d);
                }
                ZipEntry item=new ZipEntry(e.getName());item.setTime(315532800000L);out.putNextEntry(item);out.write(bytes);out.closeEntry();
            }
        }
    }
}
