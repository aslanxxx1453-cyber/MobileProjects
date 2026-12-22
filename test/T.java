import tr.dosyagezgini.app.*; import java.io.*; import java.util.*; import java.nio.file.*;
public class T { static int n; static void ok(boolean b,String m){ if(!b) throw new AssertionError(m); n++; }
 static void w(File f,String s)throws Exception{ f.getParentFile().mkdirs(); Files.write(f.toPath(),s.getBytes()); } static String r(File f)throws Exception{return new String(Files.readAllBytes(f.toPath()));}
 static FileOps.Conflict c(final int a){return (x,y)->a;}
 public static void main(String[] z)throws Exception{
  File R=Files.createTempDirectory("t").toFile(), A=new File(R,"a"),B=new File(R,"b"); B.mkdirs(); FileOps.Progress p=new FileOps.Progress();
  w(new File(A,"x/1.txt"),"one"); w(new File(A,"x/y/2.txt"),"two"); File X=new File(A,"x");
  FileOps.transfer(Arrays.asList(X),B,false,c(2),p); ok(r(new File(B,"x/y/2.txt")).equals("two")&&p.failed==0,"copy"); ok(p.done==6&&p.total==6,"prog");
  w(new File(A,"x/1.txt"),"ONE!"); FileOps.transfer(Arrays.asList(X),B,false,c(2),p); ok(r(new File(B,"x/1.txt")).equals("one"),"skip");
  FileOps.transfer(Arrays.asList(X),B,false,c(1),p); ok(r(new File(B,"x/1.txt")).equals("ONE!"),"replace");
  FileOps.transfer(Arrays.asList(X),B,false,c(3),p); ok(new File(B,"x/1 (2).txt").exists(),"keep");
  FileOps.transfer(Arrays.asList(X),A,false,c(2),p); ok(new File(A,"x (2)/y/2.txt").exists(),"samedir"); ok(p.failed==0,"nofail");
  FileOps.transfer(Arrays.asList(X),new File(X,"y"),true,c(1),p); ok(p.failed==1&&X.exists(),"self"); p=new FileOps.Progress();
  FileOps.transfer(Arrays.asList(X),B,true,c(2),p); ok(X.exists()&&new File(X,"1.txt").exists(),"move-skip keeps source");
  FileOps.transfer(Arrays.asList(X),B,true,c(1),p); ok(!X.exists()&&p.failed==0,"move-merge");
  FileOps.transfer(Arrays.asList(new File(B,"x")),A,true,c(2),p); ok(X.exists()&&!new File(B,"x").exists(),"move");
  // cross device
  File S=new File("/dev/shm/dgt"); S.mkdirs(); FileOps.transfer(Arrays.asList(X),S,true,c(2),p); ok(!X.exists()&&new File(S,"x/y/2.txt").exists(),"xdev"); FileOps.transfer(Arrays.asList(new File(S,"x")),A,true,c(2),p); ok(X.exists()&&S.list().length==0,"xdev back"); S.delete();
  FileOps.trash(Arrays.asList(X),R,p); ok(!X.exists(),"trash"); List<FileOps.Trashed> t=FileOps.listTrash(R); ok(t.size()==1&&t.get(0).original.equals(X.getPath()),"list");
  X.mkdirs(); FileOps.restore(t.get(0),p); ok(new File(A,"x (3)/y/2.txt").exists()&&FileOps.listTrash(R).isEmpty(),"restore "+Arrays.toString(A.list()));
  FileOps.trash(Arrays.asList(R),R,p); ok(R.exists()&&p.failed==1,"root"); p=new FileOps.Progress();
  File Z=new File(B,"ş.zip"); FileOps.zip(Arrays.asList(new File(A,"x (3)")),Z,p); File U=new File(B,"u"); FileOps.unzip(Z,U,p); ok(r(new File(U,"x (3)/y/2.txt")).equals("two")&&p.failed==0,"zip");
  try(java.util.zip.ZipOutputStream o=new java.util.zip.ZipOutputStream(new FileOutputStream(new File(B,"e.zip")))){o.putNextEntry(new java.util.zip.ZipEntry("../../evil"));o.write(1);} FileOps.unzip(new File(B,"e.zip"),new File(B,"e"),p); ok(p.failed==1&&!new File(R,"evil").exists(),"slip");
  p=new FileOps.Progress(); byte[] big=new byte[3000000]; Files.write(new File(A,"big").toPath(),big); p.cancelled=true; try{FileOps.transfer(Arrays.asList(new File(A,"big")),B,false,c(1),p);ok(false,"c");}catch(IOException e){} 
  for(String s:B.list()) ok(!s.endsWith(".dgpart"),"left");
  p=new FileOps.Progress(); List<File> o=new ArrayList<>(); w(new File(A,"IĞDIR Şarkı.mp3"),""); FileOps.search(R,FileOps.fold("ığdır sarki"),false,o,9,p); ok(o.size()==1,"search");
  java.text.Collator co=java.text.Collator.getInstance(new Locale("tr")); String[] a={"Dosya 10","dosya 2","Çay","Can","Dosya 02b"}; Arrays.sort(a,(q,v)->FileOps.natural(co,q,v)); System.out.println(Arrays.toString(a));
  File q=new File(A,"abc"); w(q,"1"); ok(FileOps.rename(q,new File(A,"ABC"))&&new File(A,"ABC").exists(),"case"); w(q,"2"); ok(!FileOps.rename(q,new File(A,"big")),"nooverwrite");
  ok(FileOps.badName("a/b")!=null&&FileOps.badName("ok")==null,"bad"); System.out.println(FileOps.size(1536)+" "+FileOps.size(5L<<30)); FileOps.deleteTree(R,new FileOps.Progress()); ok(!R.exists(),"del"); System.out.println(n+" OK"); } }
