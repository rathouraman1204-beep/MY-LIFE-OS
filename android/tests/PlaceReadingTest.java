package life.os.mobile;
public class PlaceReadingTest {
  public static void main(String[] args) {
    assert PlaceReading.classify(20, 15, 1200);
    assert !PlaceReading.classify(550, 50, 1200);
    assert PlaceReading.classify(120, 30, 0) == null;
    assert PlaceReading.classify(180, 30, 0) == null;
    assert PlaceReading.classify(0, 101, 0) == null;
    assert PlaceReading.classify(0, 10, 130000) == null;
    assert PlaceReading.classify(Float.NaN, 30, 1) == null;
    assert PlaceReading.repeat(true, true, 1000, 4000);
    assert !PlaceReading.repeat(false, true, 1000, 4000);
    assert !PlaceReading.repeat(true, true, 1000, 901000);
    assert PlaceReading.remind(1000,301000,true,false);
    assert PlaceReading.remind(1000,301000,false,true);
    assert !PlaceReading.remind(1000,301000,true,true);
    assert !PlaceReading.remind(1000,301000,false,false);
    assert !PlaceReading.remind(1000,300999,true,false);
    assert !PlaceReading.remind(1000,901000,true,false);
    System.out.println("PlaceReading tests passed");
  }
}
