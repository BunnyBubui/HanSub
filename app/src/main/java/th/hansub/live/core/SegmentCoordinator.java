package th.hansub.live.core;

/** Main-thread owned revision gate; a partial and final share one utterance ID.
 * Late responses never overwrite a newer caption, and cloud wins over local.
 */
public final class SegmentCoordinator {
    public static final class Ticket {
        public final long segmentId, revision;
        public final boolean isFinal;
        private Ticket(long segmentId,long revision,boolean isFinal) {
            this.segmentId=segmentId; this.revision=revision; this.isFinal=isFinal;
        }
    }
    private long segment=1, revision;
    private Ticket current;
    private boolean cloudApplied;
    public Ticket issue(boolean isFinal) {
        current=new Ticket(segment,++revision,isFinal);
        cloudApplied=false;
        if(isFinal) segment++;
        return current;
    }
    public boolean isCurrent(Ticket ticket) {return current!=null && current==ticket;}
    public boolean acceptLocal(Ticket ticket) {return isCurrent(ticket) && !cloudApplied;}
    public boolean acceptCloud(Ticket ticket) {
        if(!isCurrent(ticket) || !ticket.isFinal) return false;
        cloudApplied=true; return true;
    }
    public void invalidate() {current=null; cloudApplied=false;}
    public void abandonPartial() {if(current!=null && !current.isFinal){invalidate(); segment++;}}
}
