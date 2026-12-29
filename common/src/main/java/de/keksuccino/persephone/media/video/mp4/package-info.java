/**
 * Reads MP4 files. {@link de.keksuccino.persephone.media.video.mp4.Mp4Demuxer} is the only class that others need.<br>
 * {@link de.keksuccino.persephone.media.video.mp4.Movie} and {@link de.keksuccino.persephone.media.video.mp4.TrackBox} read the header of the file. After that, every track gets read on its own:
 * <ul>
 *     <li>{@link de.keksuccino.persephone.media.video.mp4.SampleTable} knows the samples that the header describes, {@link de.keksuccino.persephone.media.video.mp4.FragmentReader} the ones in movie
 *     fragments. Both only read small parts of the lists in the file, no matter how long the video is.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.mp4.SampleReader} goes through all of them in order, and {@link de.keksuccino.persephone.media.video.mp4.SampleSearch} finds the one for a time.</li>
 *     <li>{@link de.keksuccino.persephone.media.video.mp4.PacketReader} turns samples into packets, with the times from the {@link de.keksuccino.persephone.media.video.mp4.EditList}.</li>
 * </ul>
 */
package de.keksuccino.persephone.media.video.mp4;
