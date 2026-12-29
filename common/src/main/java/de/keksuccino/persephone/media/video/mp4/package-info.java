/**
 * Reads MP4 files. {@link Mp4Demuxer} is the only class that others need.<br>
 * {@link Movie} and {@link TrackBox} read the header of the file, and {@link MediaTracks} describes its tracks for everybody else. After that, every track gets read on its own:
 * <ul>
 *     <li>{@link SampleTable} knows the samples that the header describes, {@link FragmentReader} the ones in movie fragments. Both only read small parts of the lists in the file, no matter how long the
 *     video is.</li>
 *     <li>{@link SampleReader} goes through all of them in order, and {@link SampleSearch} finds the one for a time.</li>
 *     <li>{@link PacketReader} turns samples into packets, with the times from the {@link EditList}.</li>
 * </ul>
 * Every box of the specification (ISO/IEC 14496-12) belongs to one class:
 * <ul>
 *     <li>moov, mvhd, mvex, mehd: {@link Movie}</li>
 *     <li>trak and the small boxes in it, like tkhd, mdhd, hdlr, udta: {@link TrackBox}</li>
 *     <li>stsd: {@link SampleDescription}, with {@link CodecSetup} and {@link ElementaryStream} for the setup data of the codecs</li>
 *     <li>elst: {@link EditList}</li>
 *     <li>stbl: {@link SampleTable}, with {@link DecodingTimes} (stts), {@link TimeOffsets} (ctts), {@link SampleChunks} (stsc) and {@link SampleSizes} (stsz, stz2)</li>
 *     <li>moof: {@link FragmentReader}, with {@link TrackFragmentHeader} (traf, tfhd, tfdt), {@link TrackRun} (trun) and {@link FragmentDefaults} (trex)</li>
 *     <li>sidx, mfra, tfra: {@link FragmentIndex}</li>
 * </ul>
 */
package de.keksuccino.persephone.media.video.mp4;
