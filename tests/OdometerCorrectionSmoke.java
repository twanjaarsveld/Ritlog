package nl.ritlog.app;
public class OdometerCorrectionSmoke {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static void near(double a,double b){check(Math.abs(a-b)<0.000001,a+" != "+b);}
    public static void main(String[] args){
        Trip active=new Trip();
        check(!Trip.finite(active.fromOdo),"Starts without odometer");
        active.meters=2400;
        active.correctCurrentOdo(123456);
        near(active.fromOdo,123453.6);near(active.toOdo,123456);
        near(active.meters,2400);check(active.estimated,"Trip remains marked as estimate");
        active.meters+=1400;active.toOdo=active.fromOdo+active.meters/1000.0;near(active.toOdo,123457.4);
        active.correctCurrentOdo(123458);
        near(active.fromOdo,123454.2);near(active.toOdo,123458);near(active.meters,3800);
        active.correctCurrentOdo(123457);near(active.toOdo,123457);
        try{active.correctCurrentOdo(2);throw new AssertionError("Invalid odometer accepted");}catch(IllegalArgumentException expected){}
        near(active.toOdo,123457);
        check(!Trip.validOdo(Double.NaN)&&!Trip.validOdo(-1)&&!Trip.validOdo(1.5)&&Trip.validOdo(0),"Validation");
        System.out.println("Active trip initial and adjusted odometer, GPS retention, and invalid input: PASS");
    }
}
