import { useEffect, useId, useRef, useState } from 'react'
import { ChevronDownIcon, CheckMarkIcon } from './icons.jsx'

/**
 * 디자인을 입힌 선택 상자. 브라우저 기본 <select>는 열리는 목록이 OS 모양이라 글꼴·색을 맞출 수 없어서 직접 만든다.
 * 키보드: 버튼에서 ↓·↑·Enter·Space로 열고, 목록에서 ↑·↓·Home·End로 움직여 Enter·Space로 고르고, Esc로 닫는다.
 * options: [{ value, label }]
 */
export default function Dropdown({ label, value, options, onChange }) {
  const [open, setOpen] = useState(false)
  const [active, setActive] = useState(0)
  const rootRef = useRef(null)
  const buttonRef = useRef(null)
  const listRef = useRef(null)
  const id = useId()
  const selectedIndex = Math.max(0, options.findIndex((option) => option.value === value))

  // 바깥을 누르면 닫는다
  useEffect(() => {
    if (!open) {
      return undefined
    }
    const onPointerDown = (event) => {
      if (!rootRef.current?.contains(event.target)) {
        setOpen(false)
      }
    }
    document.addEventListener('pointerdown', onPointerDown)
    return () => document.removeEventListener('pointerdown', onPointerDown)
  }, [open])

  useEffect(() => {
    if (open) {
      listRef.current?.focus()
    }
  }, [open])

  // 키보드로 움직인 항목이 목록 밖에 있으면 보이게 스크롤한다
  useEffect(() => {
    if (open) {
      listRef.current?.querySelector(`[data-index="${active}"]`)?.scrollIntoView({ block: 'nearest' })
    }
  }, [open, active])

  function openList() {
    setActive(selectedIndex)
    setOpen(true)
  }

  function close(returnFocus = true) {
    setOpen(false)
    if (returnFocus) {
      buttonRef.current?.focus()
    }
  }

  function choose(index) {
    close()
    if (options[index].value !== value) {
      onChange(options[index].value)
    }
  }

  function onButtonKeyDown(event) {
    if (['ArrowDown', 'ArrowUp', 'Enter', ' '].includes(event.key)) {
      event.preventDefault()
      openList()
    }
  }

  function onListKeyDown(event) {
    const last = options.length - 1
    const moves = {
      ArrowDown: (i) => Math.min(last, i + 1),
      ArrowUp: (i) => Math.max(0, i - 1),
      Home: () => 0,
      End: () => last,
    }
    if (moves[event.key]) {
      event.preventDefault()
      setActive(moves[event.key])
    } else if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault()
      choose(active)
    } else if (event.key === 'Escape') {
      event.preventDefault()
      close()
    } else if (event.key === 'Tab') {
      close(false)
    }
  }

  return (
    <div className="dropdown" ref={rootRef}>
      <span className="dropdown-label" id={`${id}label`}>{label}</span>
      <div className="dropdown-anchor">
        <button type="button" ref={buttonRef} className="dropdown-button" aria-haspopup="listbox" aria-expanded={open}
                aria-labelledby={`${id}label ${id}value`} onClick={() => (open ? close() : openList())} onKeyDown={onButtonKeyDown}>
          <span id={`${id}value`}>{options[selectedIndex]?.label}</span>
          <ChevronDownIcon />
        </button>
        {open && (
          <ul className="dropdown-list" role="listbox" tabIndex={-1} ref={listRef} aria-labelledby={`${id}label`}
              aria-activedescendant={`${id}option${active}`} onKeyDown={onListKeyDown}>
            {options.map((option, index) => (
              <li key={option.value} id={`${id}option${index}`} data-index={index} role="option"
                  aria-selected={index === selectedIndex} className={`dropdown-option ${index === active ? 'active' : ''}`}
                  onPointerMove={() => setActive(index)} onClick={() => choose(index)}>
                <span>{option.label}</span>
                {index === selectedIndex && <CheckMarkIcon />}
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  )
}
