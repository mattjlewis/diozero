package com.diozero.internal.provider.mock.devices;

/*-
 * #%L
 * Organisation: diozero
 * Project:      diozero - Mock provider
 * Filename:     MockAt24c512c.java
 * 
 * This file is part of the diozero project. More information about this project
 * can be found at https://www.diozero.com/.
 * %%
 * Copyright (C) 2016 - 2026 diozero
 * %%
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * 
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 * 
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 * #L%
 */

import java.util.Arrays;

import org.tinylog.Logger;

import com.diozero.api.I2CDevice.ProbeMode;
import com.diozero.api.RuntimeIOException;
import com.diozero.internal.spi.InternalI2CDeviceInterface;

/**
 * Mock I2C EEPROM device modeled after the Microchip AT24C512C (512-Kbit / 65,536 x 8-bit,
 * 128-byte page size, 16-bit word addressing, default 7-bit address 0x50).
 */
public class MockAt24c512c implements InternalI2CDeviceInterface {
	public static final int DEFAULT_ADDRESS = 0x50;
	public static final int DEFAULT_MEMORY_SIZE_BYTES = 65_536;
	public static final int DEFAULT_PAGE_SIZE_BYTES = 128;

	private final String key;
	private final int controller;
	private final int address;
	private final byte[] memory;
	private final int pageSizeBytes;
	private int currentAddress;
	private boolean writeProtected;
	private boolean open;
	private boolean child;

	public MockAt24c512c(String key) {
		this(key, 0, DEFAULT_ADDRESS, DEFAULT_MEMORY_SIZE_BYTES, DEFAULT_PAGE_SIZE_BYTES);
	}

	public MockAt24c512c(String key, int controller, int address) {
		this(key, controller, address, DEFAULT_MEMORY_SIZE_BYTES, DEFAULT_PAGE_SIZE_BYTES);
	}

	public MockAt24c512c(String key, int controller, int address, int memorySizeBytes) {
		this(key, controller, address, memorySizeBytes, DEFAULT_PAGE_SIZE_BYTES);
	}

	public MockAt24c512c(String key, int controller, int address, int memorySizeBytes, int pageSizeBytes) {
		if (memorySizeBytes <= 0) {
			throw new IllegalArgumentException("memorySizeBytes must be > 0");
		}
		if (pageSizeBytes <= 0 || (pageSizeBytes & (pageSizeBytes - 1)) != 0) {
			throw new IllegalArgumentException("pageSizeBytes must be a positive power of 2");
		}
		this.key = key;
		this.controller = controller;
		this.address = address;
		this.memory = new byte[memorySizeBytes];
		Arrays.fill(this.memory, (byte) 0xFF);
		this.pageSizeBytes = pageSizeBytes;
		this.currentAddress = 0;
		this.open = true;
	}

	private void checkOpen() {
		if (!open) {
			throw new RuntimeIOException("I2C device " + key + " is closed");
		}
	}

	@Override
	public int getController() {
		return controller;
	}

	@Override
	public int getAddress() {
		return address;
	}

	@Override
	public String getKey() {
		return key;
	}

	@Override
	public void close() throws RuntimeIOException {
		open = false;
	}

	@Override
	public boolean isOpen() {
		return open;
	}

	@Override
	public boolean isChild() {
		return child;
	}

	@Override
	public void setChild(boolean child) {
		this.child = child;
	}

	public int getCurrentAddress() {
		return currentAddress;
	}

	public byte[] getMemory() {
		return memory;
	}

	public boolean isWriteProtected() {
		return writeProtected;
	}

	public void setWriteProtected(boolean writeProtected) {
		this.writeProtected = writeProtected;
	}

	@Override
	public boolean probe(ProbeMode mode) throws RuntimeIOException {
		Logger.debug("probe({})", mode);
		return open;
	}

	@Override
	public void writeQuick(byte bit) throws RuntimeIOException {
		checkOpen();
		Logger.debug("writeQuick({})", Byte.valueOf(bit));
	}

	@Override
	public byte readByte() throws RuntimeIOException {
		checkOpen();
		byte value = memory[currentAddress];
		Logger.debug("readByte() at 0x{} -> 0x{}", Integer.toHexString(currentAddress),
				Integer.toHexString(value & 0xFF));
		currentAddress = (currentAddress + 1) % memory.length;
		return value;
	}

	@Override
	public void writeByte(byte data) throws RuntimeIOException {
		checkOpen();
		currentAddress = (data & 0xFF) % memory.length;
		Logger.debug("writeByte(0x{}) -> currentAddress=0x{}", Integer.toHexString(data & 0xFF),
				Integer.toHexString(currentAddress));
	}

	@Override
	public int readBytes(byte[] buffer) throws RuntimeIOException {
		checkOpen();
		if (buffer == null) {
			return 0;
		}
		for (int i = 0; i < buffer.length; i++) {
			buffer[i] = memory[currentAddress];
			currentAddress = (currentAddress + 1) % memory.length;
		}
		Logger.debug("readBytes({})", Integer.valueOf(buffer.length));
		return buffer.length;
	}

	@Override
	public void writeBytes(byte... data) throws RuntimeIOException {
		checkOpen();
		if (data == null || data.length == 0) {
			return;
		}
		if (data.length == 1) {
			currentAddress = (data[0] & 0xFF) % memory.length;
			Logger.debug("writeBytes(1 byte) -> currentAddress=0x{}", Integer.toHexString(currentAddress));
			return;
		}
		currentAddress = (((data[0] & 0xFF) << 8) | (data[1] & 0xFF)) % memory.length;
		Logger.debug("writeBytes({} bytes) starting at 0x{}", Integer.valueOf(data.length),
				Integer.toHexString(currentAddress));
		if (data.length == 2 || writeProtected) {
			return;
		}
		int pageMask = pageSizeBytes - 1;
		int pageBase = currentAddress & ~pageMask;
		int pageOffset = currentAddress & pageMask;
		for (int i = 2; i < data.length; i++) {
			memory[pageBase | pageOffset] = data[i];
			pageOffset = (pageOffset + 1) & pageMask;
		}
		currentAddress = pageBase | pageOffset;
	}

	@Override
	public void readWrite(I2CMessage[] messages, byte[] buffer) {
		checkOpen();
		if (messages == null || buffer == null) {
			return;
		}
		int offset = 0;
		for (I2CMessage msg : messages) {
			int len = msg.getLength();
			if (msg.isRead()) {
				byte[] readBuf = new byte[len];
				readBytes(readBuf);
				System.arraycopy(readBuf, 0, buffer, offset, len);
			} else {
				byte[] writeBuf = Arrays.copyOfRange(buffer, offset, offset + len);
				writeBytes(writeBuf);
			}
			offset += len;
		}
	}

	@Override
	public byte readByteData(int register) throws RuntimeIOException {
		checkOpen();
		int reg = Math.floorMod(register, memory.length);
		return memory[reg];
	}

	@Override
	public void writeByteData(int register, byte data) throws RuntimeIOException {
		checkOpen();
		if (writeProtected) {
			return;
		}
		int reg = Math.floorMod(register, memory.length);
		memory[reg] = data;
	}

	@Override
	public short readWordData(int register) throws RuntimeIOException {
		checkOpen();
		int reg = Math.floorMod(register, memory.length);
		int next = (reg + 1) % memory.length;
		return (short) ((memory[reg] & 0xFF) | ((memory[next] & 0xFF) << 8));
	}

	@Override
	public void writeWordData(int register, short data) throws RuntimeIOException {
		checkOpen();
		if (writeProtected) {
			return;
		}
		int reg = Math.floorMod(register, memory.length);
		int next = (reg + 1) % memory.length;
		memory[reg] = (byte) (data & 0xFF);
		memory[next] = (byte) ((data >> 8) & 0xFF);
	}

	@Override
	public short processCall(int register, short data) throws RuntimeIOException {
		throw new UnsupportedOperationException();
	}

	@Override
	public byte[] readBlockData(int register) throws RuntimeIOException {
		byte[] buffer = new byte[MAX_I2C_BLOCK_SIZE];
		readI2CBlockData(register, buffer);
		return buffer;
	}

	@Override
	public void writeBlockData(int register, byte... data) throws RuntimeIOException {
		writeI2CBlockData(register, data);
	}

	@Override
	public byte[] blockProcessCall(int register, byte... txData) throws RuntimeIOException {
		throw new UnsupportedOperationException();
	}

	@Override
	public int readI2CBlockData(int register, byte[] buffer) throws RuntimeIOException {
		checkOpen();
		currentAddress = Math.floorMod(register, memory.length);
		return readBytes(buffer);
	}

	@Override
	public void writeI2CBlockData(int register, byte... data) throws RuntimeIOException {
		checkOpen();
		if (data == null || writeProtected) {
			return;
		}
		currentAddress = Math.floorMod(register, memory.length);
		for (byte b : data) {
			memory[currentAddress] = b;
			currentAddress = (currentAddress + 1) % memory.length;
		}
	}
}
